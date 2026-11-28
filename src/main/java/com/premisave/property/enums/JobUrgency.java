package com.premisave.property.enums;

public enum JobUrgency {
    LOW("Whenever suits"),
    NORMAL("This week"),
    URGENT("Today or as soon as possible");

    private final String label;

    JobUrgency(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
