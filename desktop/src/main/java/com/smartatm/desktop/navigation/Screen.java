/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.navigation;

/**
 *
 * @author styve-ndabo
 */
public enum Screen {

    WELCOME("welcome.fxml"),

    CARD_SELECTION("card-selection.fxml"),

    PIN_ENTRY("pin-entry.fxml"),

    DASHBOARD("dashboard.fxml"),

    BALANCE("balance.fxml"),

    WITHDRAWAL("withdrawal.fxml"),

    DEPOSIT("deposit.fxml"),

    HISTORY("history.fxml"),

    TRANSFER("transfer.fxml"),

    CHANGE_PIN("change-pin.fxml"),

    GOODBYE("goodbye.fxml");

    private static final String BASE_PATH =
            "/com/smartatm/desktop/views/";

    private final String fileName;

    Screen(String fileName) {
        this.fileName = fileName;
    }

    public String getResourcePath() {
        return BASE_PATH + fileName;
    }

    public boolean requiresAuthentication() {
        return switch (this) {

            case DASHBOARD,
                 BALANCE,
                 WITHDRAWAL,
                 DEPOSIT,
                 HISTORY,
                 TRANSFER,
                 CHANGE_PIN -> true;

            default -> false;
        };
    }
}
