package com.thirdstone.commerce.testkit.shop;

import com.thirdstone.commerce.testkit.TestkitProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The DEV administrator, always, and the test data, when it is switched on
 * (ADR-033). At startup only the administrator is made (through the real sign-up
 * flow, as a person would): it is setup, not data, and nobody could sign in to
 * the console without it. Test data — a shopper account, about two dozen products
 * and their stock, through the back-office API — is seeded when the switch goes
 * on, and stock is then kept topped up so the simulation never runs dry, except
 * for one product that is always sold out. Idempotent: seeding again changes
 * nothing already there. Switching off stops the top-ups and keeps the data.
 */
@Component
public class Seeder {
    private static final String KITCHEN = "kitchen";
    private static final String CLOTHING = "clothing";
    private static final String BOOKS = "books";
    private static final String STATIONERY = "stationery";


    private static final Logger log = LoggerFactory.getLogger(Seeder.class);
    public static final String SHOPPER_EMAIL = "shopper@example.com";
    public static final String SOLD_OUT = "SOLD-OUT-LAMP";
    static final String ADMIN_IP = "198.18.255.1";
    static final String SHOPPER_IP = "198.18.255.2";

    record Product(String sku, String name, String category, long priceCents, String description) {
    }

    static final List<Product> PRODUCTS = List.of(
            new Product("MUG-BLUE", "Blue enamel mug", KITCHEN, 1250, "A sturdy enamel mug, 350 ml."),
            new Product("MUG-RED", "Red enamel mug", KITCHEN, 1250, "The same mug, in red."),
            new Product("PLATE-SET", "Stoneware plate set", KITCHEN, 4800, "Four plates, glazed stoneware."),
            new Product("KNIFE-CHEF", "Chef's knife", KITCHEN, 6900, "20 cm carbon steel blade."),
            new Product("BOARD-OAK", "Oak chopping board", KITCHEN, 3500, "End-grain oak, oiled."),
            new Product("KETTLE-STEEL", "Stovetop kettle", KITCHEN, 4200, "Stainless steel, 1.5 l."),
            new Product("TEE-WHITE-M", "White T-shirt (M)", CLOTHING, 1999, "Organic cotton, medium."),
            new Product("TEE-WHITE-L", "White T-shirt (L)", CLOTHING, 1999, "Organic cotton, large."),
            new Product("HOODIE-GREY", "Grey hoodie", CLOTHING, 5500, "Brushed fleece, unisex."),
            new Product("SOCKS-WOOL", "Wool socks", CLOTHING, 1400, "Merino blend, three pairs."),
            new Product("CAP-NAVY", "Navy cap", CLOTHING, 2200, "Cotton twill, adjustable."),
            new Product("SCARF-KNIT", "Knitted scarf", CLOTHING, 3100, "Lambswool, 180 cm."),
            new Product("BOOK-COOK", "Weeknight cookbook", BOOKS, 2600, "120 recipes, 30 minutes each."),
            new Product("BOOK-MAPS", "Atlas of small places", BOOKS, 3400, "Hand-drawn maps."),
            new Product("BOOK-PUZZLE", "Puzzle collection", BOOKS, 1500, "Two hundred logic puzzles."),
            new Product("NOTEBOOK-A5", "A5 notebook", STATIONERY, 900, "Dot grid, 160 pages."),
            new Product("PEN-FOUNTAIN", "Fountain pen", STATIONERY, 3900, "Steel nib, refillable."),
            new Product("INK-BLUE", "Blue ink bottle", STATIONERY, 1100, "50 ml."),
            new Product("LAMP-DESK", "Desk lamp", "home", 6400, "Adjustable arm, warm LED."),
            new Product("CANDLE-PINE", "Pine candle", "home", 1800, "Soy wax, 40 hours."),
            new Product("PLANT-POT", "Terracotta pot", "home", 1600, "18 cm, with saucer."),
            new Product("THROW-WOOL", "Wool throw", "home", 8900, "130 × 170 cm."),
            new Product("CLOCK-WALL", "Wall clock", "home", 4500, "Silent sweep movement."),
            new Product(SOLD_OUT, "Sold-out lamp", "home", 9900, "Always out of stock: for the simulation."));

    private final Accounts accounts;
    private final Storefront storefront;
    private final TestkitProperties props;
    private final AtomicBoolean adminReady = new AtomicBoolean();
    private final AtomicBoolean seeded = new AtomicBoolean();
    private volatile boolean testData;
    private volatile Thread seeding;
    private volatile String adminToken;

    Seeder(Accounts accounts, Storefront storefront, TestkitProperties props) {
        this.accounts = accounts;
        this.storefront = storefront;
        this.props = props;
    }

    /** Whether the administrator exists and can sign in. */
    public boolean adminReady() {
        return adminReady.get();
    }

    /** Whether the test data has been seeded (it stays, once made, even when switched off). */
    public boolean seeded() {
        return seeded.get();
    }

    public boolean testData() {
        return testData;
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        Thread.ofVirtual().name("testkit-admin").start(() -> {
            for (int attempt = 1; !adminReady.get(); attempt++) {
                try {
                    ensureAdmin();
                    adminReady.set(true);
                    log.atInfo().addKeyValue("admin", props.adminEmail()).log("DEV administrator ready");
                } catch (RuntimeException e) {
                    log.atWarn().addKeyValue("attempt", attempt).log("Administrator not ready yet: {}", e.getMessage());
                    Accounts.sleep(Math.min(30_000, 2_000L * attempt));
                }
            }
        });
    }

    /**
     * Switches test data on or off. On: seeds it (in the background, retrying
     * until the shop can take it) unless already seeded, then tops stock up.
     */
    public synchronized void testData(boolean on) {
        testData = on;
        if (on && !seeded.get() && (seeding == null || !seeding.isAlive())) {
            seeding = Thread.ofVirtual().name("testkit-seed").start(() -> {
                for (int attempt = 1; testData && !seeded.get(); attempt++) {
                    try {
                        seed();
                        seeded.set(true);
                        log.atInfo().addKeyValue("products", PRODUCTS.size()).log("Test data seeded");
                    } catch (RuntimeException e) {
                        log.atWarn().addKeyValue("attempt", attempt).log("Seeding not possible yet: {}", e.getMessage());
                        Accounts.sleep(Math.min(30_000, 2_000L * attempt));
                    }
                }
            });
        }
    }

    void ensureAdmin() {
        if (props.adminPassword() == null || props.adminPassword().isBlank()) {
            throw new IllegalStateException("DEV_ADMIN_PASSWORD must be set");
        }
        adminToken = accounts.signIn(props.adminEmail(), props.adminPassword(), ADMIN_IP);
    }

    void seed() {
        if (!adminReady.get()) {
            throw new IllegalStateException("the administrator is not ready yet");
        }
        if (props.shopperPassword() == null || props.shopperPassword().isBlank()) {
            throw new IllegalStateException("DEV_SHOPPER_PASSWORD must be set");
        }
        accounts.signIn(SHOPPER_EMAIL, props.shopperPassword(), SHOPPER_IP);
        for (Product p : PRODUCTS) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("name", p.name());
            body.put("description", p.description());
            body.put("category", p.category());
            body.put("priceCents", p.priceCents());
            body.put("currency", "USD");
            body.put("imageKey", null);
            body.put("active", true);
            require(storefront.put("/api/v1/backoffice/catalog/products/" + p.sku(), ADMIN_IP, admin(), body),
                    "product " + p.sku());
        }
        stock();
    }

    /** While test data is on: keeps every seeded product but the sold-out one well stocked. */
    @Scheduled(fixedDelay = 30_000, initialDelay = 60_000)
    void topUp() {
        if (testData && seeded.get()) {
            stock();
        }
    }

    private void stock() {
        Map<String, JsonNode> stock = currentStock();
        if (stock == null) {
            return;
        }
        for (Product p : PRODUCTS) {
            JsonNode level = stock.get(p.sku());
            int onHand = level == null ? 0 : level.path("onHand").asInt();
            int wanted = wantedOnHand(p, level, onHand);
            if (wanted >= 0 && (level == null || wanted != onHand)) {
                storefront.put("/api/v1/backoffice/inventory/stock/" + p.sku(), ADMIN_IP, admin(),
                        Map.of("onHand", wanted));
            }
        }
    }

    /** Every stock level by SKU, or null if the back office did not answer. */
    private Map<String, JsonNode> currentStock() {
        Map<String, JsonNode> stock = new LinkedHashMap<>();
        for (int page = 0; page < 10; page++) {
            Storefront.Answer answer = storefront.get("/api/v1/backoffice/inventory/stock?size=50&page=" + page,
                    ADMIN_IP, admin());
            if (!answer.ok()) {
                return null;
            }
            answer.body().path("items").forEach(s -> stock.put(s.path("sku").asString(), s));
            if (answer.body().path("items").size() < 50) {
                break;
            }
        }
        return stock;
    }

    /** The sold-out product stays at none; others are topped up when low; -1 leaves a level alone. */
    private static int wantedOnHand(Product p, JsonNode level, int onHand) {
        if (p.sku().equals(SOLD_OUT)) {
            return 0;
        }
        int available = level == null ? 0 : level.path("available").asInt();
        return available < 200 ? onHand + 500 : -1;
    }

    /** The administrator's token, signing in again when it has expired. */
    private String admin() {
        Storefront.Answer me = storefront.get("/api/v1/users/me", ADMIN_IP, adminToken);
        if (me.status() == 401) {
            adminToken = accounts.signIn(props.adminEmail(), props.adminPassword(), ADMIN_IP);
        }
        return adminToken;
    }

    private static void require(Storefront.Answer answer, String what) {
        if (!answer.ok()) {
            throw new IllegalStateException("Could not seed " + what + ": " + answer.status() + " " + answer.body());
        }
    }
}
