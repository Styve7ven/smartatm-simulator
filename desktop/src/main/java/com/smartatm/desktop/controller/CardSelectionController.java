/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.controller;

import com.smartatm.desktop.config.AppConfig;
import com.smartatm.desktop.context.ApplicationContext;
import com.smartatm.desktop.model.DemoCard;
import com.smartatm.desktop.navigation.NavigationManager;
import com.smartatm.desktop.navigation.Screen;
import com.smartatm.desktop.navigation.ScreenController;

import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import org.kordamp.ikonli.javafx.FontIcon;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

/**
 *
 * @author styve-ndabo
 */
public final class CardSelectionController
        implements ScreenController {

    @FXML private Label titleLabel;

    @FXML private Label subtitleLabel;

    @FXML private Label terminalLabel;

    @FXML private Label versionLabel;

    @FXML private Label selectedCardLabel;

    @FXML private HBox cardsRowOne;

    @FXML private HBox cardsRowTwo;

    @FXML private Button continueButton;

    @FXML private Button cancelButton;

    private ApplicationContext context;

    private NavigationManager navigation;

    private DemoCard selectedCard;

    private final Map<DemoCard, Button> cardButtons =
            new EnumMap<>(DemoCard.class);

    @Override
    public void configure(
            ApplicationContext context,
            NavigationManager navigation
    ) {

        this.context = context;

        this.navigation = navigation;
    }

    @Override
    public void onEnter() {

        terminalLabel.setText(
                AppConfig.TERMINAL_ID
        );

        versionLabel.setText(
                "v" + AppConfig.APP_VERSION
        );

        applyLanguage();

        buildCards();

        context.getSelectedCard()
                .ifPresent(this::selectCard);
    }

    private String tr(String fr, String en) {

        return context.getLanguageManager()
                .translate(fr, en);
    }

    private void applyLanguage() {

        titleLabel.setText(
                tr(
                    "Sélectionnez votre carte",
                    "Select your card"
                )
        );

        subtitleLabel.setText(
                tr(
                    "Choisissez une carte bancaire pour continuer.",
                    "Choose a bank card to continue."
                )
        );

        selectedCardLabel.setText(
                tr(
                    "Aucune carte sélectionnée",
                    "No card selected"
                )
        );

        continueButton.setText(
                tr("Continuer", "Continue")
        );

        cancelButton.setText(
                tr(
                    "Annuler et éjecter la carte",
                    "Cancel and eject card"
                )
        );

        continueButton.setDisable(true);
    }

    private void buildCards() {

        cardsRowOne.getChildren().clear();

        cardsRowTwo.getChildren().clear();

        cardButtons.clear();

        DemoCard[] cards = DemoCard.values();

        for (int i = 0; i < cards.length; i++) {

            Button button = createCard(cards[i]);

            if (i < 2) {

                cardsRowOne.getChildren().add(button);

            } else {

                cardsRowTwo.getChildren().add(button);
            }
        }
    }

    private Button createCard(DemoCard card) {

        Label brand = new Label("SMART BANK");

        brand.getStyleClass().add(
                "bank-card-brand"
        );

        Label debit = new Label("DEBIT");

        debit.getStyleClass().add(
                "bank-card-caption"
        );

        Region spacer = new Region();

        HBox.setHgrow(
                spacer,
                javafx.scene.layout.Priority.ALWAYS
        );

        HBox header = new HBox(
                10,
                brand,
                spacer,
                debit
        );

        header.setAlignment(Pos.CENTER_LEFT);

        Region chip = new Region();

        chip.getStyleClass().add("bank-card-chip");

        FontIcon contactless = new FontIcon(
                "mdi2w-wifi"
        );

        contactless.setIconSize(24);

        contactless.getStyleClass().add(
                "icon-white"
        );

        HBox chipRow = new HBox(
                12,
                chip,
                contactless
        );

        chipRow.setAlignment(Pos.CENTER_LEFT);

        Label number = new Label(
                card.getMaskedNumber()
        );

        number.getStyleClass().add(
                "bank-card-number"
        );

        Label caption = new Label("CARDHOLDER");

        caption.getStyleClass().add(
                "bank-card-caption"
        );

        Label holder = new Label(
                card.getCardholder().toUpperCase(
                        java.util.Locale.ROOT
                )
        );

        holder.getStyleClass().add(
                "bank-card-holder"
        );

        VBox holderBox = new VBox(
                3,
                caption,
                holder
        );

        VBox content = new VBox(
                13,
                header,
                chipRow,
                number,
                holderBox
        );

        content.setAlignment(Pos.CENTER_LEFT);

        content.setPrefWidth(275);

        Button button = new Button();

        button.setGraphic(content);

        button.getStyleClass().addAll(
                "bank-card",
                card.getStyleClass()
        );

        button.setAccessibleText(
                card.getCardholder()
                + " "
                + card.getMaskedNumber()
        );

        button.setOnAction(
                event -> selectCard(card)
        );

        cardButtons.put(card, button);

        return button;
    }

    private void selectCard(DemoCard card) {

        selectedCard = card;

        context.selectCard(card);

        cardButtons.values().forEach(button ->
                button.getStyleClass().remove(
                        "bank-card-selected"
                )
        );

        cardButtons.get(card)
                .getStyleClass()
                .add("bank-card-selected");

        selectedCardLabel.setText(
                card.getCardholder()
                + "  |  "
                + card.getMaskedNumber()
        );

        continueButton.setDisable(false);
    }

    @FXML
    private void handleContinue() {

        if (selectedCard == null) {
            return;
        }

        try {

            navigation.navigateTo(
                    Screen.PIN_ENTRY
            );

        } catch (IOException | RuntimeException exception) {

            Alert alert = new Alert(
                    Alert.AlertType.ERROR
            );

            alert.setTitle("SmartATM");

            alert.setHeaderText(tr(
                    "Impossible d'ouvrir l'écran PIN.",
                    "Unable to open the PIN screen."
            ));

            alert.initOwner(
                    continueButton.getScene().getWindow()
            );

            alert.showAndWait();
        }
    }

    @FXML
    private void handleCancel() {
        if (selectedCard == null) {
            return;
        }

        try {

            navigation.navigateTo(
                    Screen.PIN_ENTRY
            );

        } catch (IOException | RuntimeException exception) {

            Alert alert = new Alert(
                    Alert.AlertType.ERROR
            );

            alert.setTitle("SmartATM");

            alert.setHeaderText(tr(
                    "Impossible d'ouvrir l'écran PIN.",
                    "Unable to open the PIN screen."
            ));

            alert.initOwner(
                    continueButton.getScene().getWindow()
            );

            alert.showAndWait();
        }
    }
}
