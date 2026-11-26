package com.example.ecommerce_project.constants;

public enum ProductType {
    MIRROR_HANGING("სარკეზე ჩამოსაკიდი"),
    AIR_VENT_MOUNT("საჰაერო ჩამამაგრებელი"),
    KEYCHAIN("ბრელოკი"),
    HOME("სახლისთვის");

    private final String labelGe;

    ProductType(String labelGe) {
        this.labelGe = labelGe;
    }

    public String getLabelGe() {
        return labelGe;
    }
}
