package com.thirdstone.commerce.platform.events;

/** What the shipping service announces, on {@link Topics#SHIPPING}, keyed by order id. */
public final class ShippingEvents {
    private static final String ORDER_ID = "orderId";
    private static final String CARRIER = "carrier";
    private static final String TRACKING_NUMBER = "trackingNumber";
    private static final String USER_ID = "userId";
    private static final String EMAIL = "email";


    public static final String CREATED = "shipment.created";
    public static final String DISPATCHED = "shipment.dispatched";
    public static final String DELIVERED = "shipment.delivered";
    public static final String RETURN_LABEL_CREATED = "shipment.return-label-created";
    public static final String RETURN_RECEIVED = "shipment.return-received";

    /** The carrier has accepted the booking. */
    public record Created(String orderId, String shipmentId, String carrier, String trackingNumber) {
        public Created {
            Contract.id(orderId, ORDER_ID);
            Contract.id(shipmentId, "shipmentId");
            Contract.text(carrier, CARRIER, 40);
            Contract.text(trackingNumber, TRACKING_NUMBER, 64);
        }
    }

    public record Dispatched(String orderId, long userId, String email, String carrier, String trackingNumber) {
        public Dispatched {
            Contract.id(orderId, ORDER_ID);
            Contract.positive(userId, USER_ID);
            Contract.text(email, EMAIL, 254);
            Contract.text(carrier, CARRIER, 40);
            Contract.text(trackingNumber, TRACKING_NUMBER, 64);
        }
    }

    public record Delivered(String orderId, long userId, String email, String trackingNumber) {
        public Delivered {
            Contract.id(orderId, ORDER_ID);
            Contract.positive(userId, USER_ID);
            Contract.text(email, EMAIL, 254);
            Contract.text(trackingNumber, TRACKING_NUMBER, 64);
        }
    }

    public record ReturnLabelCreated(String orderId, long userId, String email, String carrier,
                                     String trackingNumber) {
        public ReturnLabelCreated {
            Contract.id(orderId, ORDER_ID);
            Contract.positive(userId, USER_ID);
            Contract.text(email, EMAIL, 254);
            Contract.text(carrier, CARRIER, 40);
            Contract.text(trackingNumber, TRACKING_NUMBER, 64);
        }
    }

    /** The returned parcel is back at the warehouse. */
    public record ReturnReceived(String orderId, String trackingNumber) {
        public ReturnReceived {
            Contract.id(orderId, ORDER_ID);
            Contract.text(trackingNumber, TRACKING_NUMBER, 64);
        }
    }

    private ShippingEvents() {
    }
}
