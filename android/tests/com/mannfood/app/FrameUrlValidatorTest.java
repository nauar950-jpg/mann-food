package com.mannfood.app;

import java.net.InetAddress;

public final class FrameUrlValidatorTest {
    private static int checks = 0;

    public static void main(String[] args) throws Exception {
        reject("https://space.hatch.invalid/bundle?app=driver");
        reject("https://foo.invalid/");
        reject("https://localhost/bundle");
        reject("https://app.localhost/bundle");
        reject("https://service.local/bundle");
        reject("https://service.internal/bundle");
        reject("https://127.0.0.1/bundle");
        reject("https://192.168.1.10/bundle");
        reject("https://10.0.0.5/bundle");
        reject("https://[::1]/bundle");
        reject("http://mann-food.workers.dev/bundle");
        reject("https://user:pass@mann-food.workers.dev/bundle");
        reject("https://mann-food.workers.dev:8443/bundle");
        reject("https://muse.ai/s/example");
        reject("https://www.google.com/recaptcha/");
        reject("https://example.com/bundle");
        reject("not a url");
        reject("");

        accept("https://mann-food.workers.dev/bundle?app=driver");
        accept("https://app.mann-food.example.org.evil.com/bundle");
        accept("https://delivery.example.co.uk/app");

        addressReject("127.0.0.1");
        addressReject("10.1.2.3");
        addressReject("172.16.0.1");
        addressReject("192.168.0.1");
        addressReject("169.254.1.1");
        addressReject("100.64.0.1");
        addressReject("192.0.2.1");
        addressReject("::1");
        addressReject("fe80::1");
        addressReject("fd00::1");
        addressAccept("8.8.8.8");
        addressAccept("2606:4700:4700::1111");

        System.out.println("FrameUrlValidatorTest OK: " + checks + " checks");
    }

    private static void accept(String url) {
        checks++;
        if (!FrameUrlValidator.isPublicHttpsUrl(url)) {
            throw new AssertionError("Expected accept: " + url);
        }
    }

    private static void reject(String url) {
        checks++;
        if (FrameUrlValidator.isPublicHttpsUrl(url)) {
            throw new AssertionError("Expected reject: " + url);
        }
    }

    private static void addressAccept(String ip) throws Exception {
        checks++;
        if (!FrameUrlValidator.isPublicAddress(InetAddress.getByName(ip))) {
            throw new AssertionError("Expected public address: " + ip);
        }
    }

    private static void addressReject(String ip) throws Exception {
        checks++;
        if (FrameUrlValidator.isPublicAddress(InetAddress.getByName(ip))) {
            throw new AssertionError("Expected non-public address: " + ip);
        }
    }
}
