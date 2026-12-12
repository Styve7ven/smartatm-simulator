/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.model;

/**
 *
 * @author styve-ndabo
 */
public enum DemoCard {

    CARD_01(
            "9999000000000001",
            "Styve Ndabo",
            "bank-card-blue"
    ),

    CARD_02(
            "9999000000000002",
            "Shekinah Soki",
            "bank-card-green"
    ),

    CARD_03(
            "9999000000000003",
            "Moise Kasumba",
            "bank-card-gray"
    ),

    CARD_04(
            "9999000000000004",
            "Destin Holusheke",
            "bank-card-purple"
    );

    private final String cardNumber;
    private final String cardholder;
    private final String styleClass;

    DemoCard(
            String cardNumber,
            String cardholder,
            String styleClass
    ) {
        this.cardNumber = cardNumber;
        this.cardholder = cardholder;
        this.styleClass = styleClass;
    }

    public String getCardNumber() {
        return cardNumber;
    }

    public String getCardholder() {
        return cardholder;
    }

    public String getStyleClass() {
        return styleClass;
    }

    public String getMaskedNumber() {

        return "•••• •••• •••• "
                + cardNumber.substring(
                        cardNumber.length() - 4
                );
    }

    public String getLastFourDigits() {

        return cardNumber.substring(
                cardNumber.length() - 4
        );
    }
}
