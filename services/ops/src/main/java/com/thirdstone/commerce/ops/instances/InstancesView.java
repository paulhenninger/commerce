package com.thirdstone.commerce.ops.instances;

import com.thirdstone.commerce.ops.incidents.IncidentService;
import com.thirdstone.commerce.ops.kafka.KafkaInspector;
import com.thirdstone.commerce.ops.metrics.Prometheus;
import com.thirdstone.commerce.platform.web.ApiException;
import com.thirdstone.commerce.platform.web.Caller;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Every instance of the system, in one list: what Prometheus scrapes, what Kafka
 * says about brokers and group members, and — in DEV — what Docker says about
 * each container, joined on the instance's address. Outside DEV the list is
 * read-only and built from Prometheus and Kafka alone.
 */
@Service
public class InstancesView {
    private static final String INSTANCE = "instance";
    private static final String SERVICE = "service";


    public record Row(String service, String name, String containerId, String state, String health, boolean scraped,
                      Double uptimeSeconds, Double heapBytes, boolean relayLeader, Map<String, List<Integer>> partitions,
                      Integer brokerId, Boolean activeController, Integer partitionsLed, boolean controllable,
                      String address) {
    }

    public record Instances(boolean control, List<Row> rows) {
    }

    private static final Set<String> ACTIONS = Set.of("start", "stop", "kill", "pause", "unpause", "restart");

    private final Prometheus prometheus;
    private final KafkaInspector kafka;
    private final ControllerClient controller;
    private final IncidentService incidents;

    InstancesView(Prometheus prometheus, KafkaInspector kafka, ControllerClient controller, IncidentService incidents) {
        this.prometheus = prometheus;
        this.kafka = kafka;
        this.controller = controller;
        this.incidents = incidents;
    }

    /** What Prometheus reports, keyed by address: one target per running service instance. */
    private record Metrics(Map<String, Prometheus.Sample> up, Map<String, Double> uptime, Map<String, Double> heap,
                           Map<String, Double> leader) {
    }

    /** What Kafka reports: which address holds which partitions, and the brokers by host. */
    private record KafkaView(Map<String, Map<String, List<Integer>>> partitions,
                             Map<String, KafkaInspector.Broker> brokers) {
    }

    public Instances instances() {
        Metrics m = metrics();
        KafkaView k = kafkaView();
        List<Row> rows = new ArrayList<>();
        JsonNode containers = controller.instances();
        Set<String> seen = new java.util.HashSet<>();
        if (containers != null) {
            for (JsonNode c : containers) {
                Row row = containerRow(c, m, k);
                if (row.address() != null) {
                    seen.add(row.address());
                }
                rows.add(row);
            }
        }
        // Outside DEV (or if the controller is away): what Prometheus and Kafka know.
        for (var e : m.up().entrySet()) {
            if (!seen.contains(e.getKey())) {
                rows.add(targetRow(e.getKey(), e.getValue(), m, k));
            }
        }
        if (containers == null) {
            for (KafkaInspector.Broker b : k.brokers().values()) {
                rows.add(new Row("kafka", b.host(), null, "running", null, false, null, null, false, Map.of(), b.id(),
                        b.controller(), b.leaderOf(), false, b.host()));
            }
        }
        rows.sort(Comparator.comparing(Row::service).thenComparing(Row::name));
        return new Instances(controller.available(), rows);
    }

    private Metrics metrics() {
        Map<String, Prometheus.Sample> up = new LinkedHashMap<>();
        for (Prometheus.Sample s : prometheus.query("up{job=~\"services|dev-tools\"}")) {
            up.put(ip(s.label(INSTANCE)), s);
        }
        return new Metrics(up, byIp(prometheus.query("process_uptime_seconds{job=~\"services|dev-tools\"}")),
                byIp(prometheus.query("sum by (instance) (jvm_memory_used_bytes{area=\"heap\"})")),
                byIp(prometheus.query("commerce_outbox_relay_leader")));
    }

    private KafkaView kafkaView() {
        Map<String, Map<String, List<Integer>>> partitions = new HashMap<>();
        Map<String, KafkaInspector.Broker> brokers = new HashMap<>();
        try {
            KafkaInspector.Cluster cluster = kafka.cluster();
            for (KafkaInspector.GroupInfo g : cluster.groups()) {
                g.partitionsByMember().forEach((member, parts) -> {
                    String address = member.split(" ")[0].replaceFirst("^/", "");
                    partitions.computeIfAbsent(address, key -> new TreeMap<>()).put(g.group(), parts);
                });
            }
            cluster.brokers().forEach(b -> brokers.put(b.host(), b));
        } catch (ApiException _) {
            // Kafka down: instances still listed, without their partitions.
        }
        return new KafkaView(partitions, brokers);
    }

    /** One container the controller runs, matched to its metrics and partitions by address. */
    private static Row containerRow(JsonNode c, Metrics m, KafkaView k) {
        String service = c.path(SERVICE).asString();
        List<String> ips = new ArrayList<>();
        c.path("ips").properties().forEach(e -> ips.add(e.getValue().asString()));
        String address = addressOf(ips, m, k);
        KafkaInspector.Broker broker = k.brokers().get(service);
        Prometheus.Sample target = address == null ? null : m.up().get(address);
        return new Row(service, c.path("name").asString(), c.path("id").asString(), c.path("state").asString(),
                c.path("health").isNull() ? null : c.path("health").asString(null),
                target != null && target.value() == 1, m.uptime().get(address), m.heap().get(address),
                m.leader().getOrDefault(address, 0.0) == 1, k.partitions().getOrDefault(address, Map.of()),
                broker == null ? null : broker.id(), broker == null ? null : broker.controller(),
                broker == null ? null : broker.leaderOf(), c.path("controllable").asBoolean(), address);
    }

    /** The container's address Prometheus scrapes, else the one Kafka knows, else its first. */
    private static String addressOf(List<String> ips, Metrics m, KafkaView k) {
        return ips.stream().filter(m.up()::containsKey).findFirst()
                .orElse(ips.stream().filter(k.partitions()::containsKey).findFirst()
                        .orElse(ips.isEmpty() ? null : ips.getFirst()));
    }

    /** A target Prometheus scrapes that no container matched. */
    private static Row targetRow(String address, Prometheus.Sample s, Metrics m, KafkaView k) {
        return new Row(s.label(SERVICE), s.label(INSTANCE), null, s.value() == 1 ? "running" : "not answering",
                null, s.value() == 1, m.uptime().get(address), m.heap().get(address),
                m.leader().getOrDefault(address, 0.0) == 1, k.partitions().getOrDefault(address, Map.of()), null, null,
                null, false, address);
    }

    public JsonNode act(Caller caller, String id, String action) {
        caller.requireAdmin();
        if (!controller.available()) {
            throw ApiException.notFound("Instance control");
        }
        if (!ACTIONS.contains(action) || !id.matches("^[A-Za-z0-9_.-]{1,64}$")) {
            throw ApiException.notFound("Action");
        }
        JsonNode result = controller.act(id, action, caller.email());
        String name = result.path("name").asString(id);
        incidents.operatorAction(caller.email(), "InstanceControl", result.path(SERVICE).asString(null),
                caller.email() + " " + action + " " + name + " (now " + result.path("state").asString("?") + ")");
        return result;
    }

    private static Map<String, Double> byIp(List<Prometheus.Sample> samples) {
        Map<String, Double> out = new HashMap<>();
        samples.forEach(s -> out.put(ip(s.label(INSTANCE)), s.value()));
        return out;
    }

    private static String ip(String instance) {
        int colon = instance.lastIndexOf(':');
        return colon > 0 ? instance.substring(0, colon) : instance;
    }
}
