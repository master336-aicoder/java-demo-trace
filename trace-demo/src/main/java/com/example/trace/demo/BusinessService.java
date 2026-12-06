package com.example.trace.demo;

/**
 * Deliberately contains ZERO tracing code. Every span attributed to this class
 * is created by the javaagent at class-load time.
 */
public class BusinessService {

    public String doOrder(String orderId) {
        doValidate(orderId);
        doCharge(orderId);
        doNotify(orderId);
        return "OK:" + orderId;
    }

    private void doValidate(String orderId) {
        nap(12);
    }

    private void doCharge(String orderId) {
        nap(20);
    }

    private void doNotify(String orderId) {
        nap(8);
    }

    private static void nap(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
