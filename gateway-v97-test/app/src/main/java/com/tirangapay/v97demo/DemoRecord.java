package com.tirangapay.v97demo;
final class DemoRecord {
    private boolean used;
    synchronized String check(String ref, long paise) {
        if (!"000000000097".equals(ref) || paise != 199900L) return "Mismatch";
        if (used) return "Duplicate rejected";
        used = true;
        return "Sample matched";
    }
}
