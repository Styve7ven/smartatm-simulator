/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.ui;

import com.smartatm.desktop.cash.CashDispensingPlan;

import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.TranslateTransition;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.util.Duration;

import java.math.BigDecimal;
import java.util.function.BiFunction;

/**
 *
 * @author styve-ndabo
 */
public final class CashDispensingView {

    private final VBox card;
    private final VBox visual;
    private final StackPane cashStack;
    private final FlowPane denominations;
    private final Label title;
    private final Label amount;
    private final Label noteCount;
    private final Label reference;
    private final Label notice;
    private final Button collectButton;

    private ParallelTransition animation;
    private boolean french;

    public CashDispensingView(
            VBox card,
            VBox visual,
            StackPane cashStack,
            FlowPane denominations,
            Label title,
            Label amount,
            Label noteCount,
            Label reference,
            Label notice,
            Button collectButton
    ) {
        this.card = card;
        this.visual = visual;
        this.cashStack = cashStack;
        this.denominations = denominations;
        this.title = title;
        this.amount = amount;
        this.noteCount = noteCount;
        this.reference = reference;
        this.notice = notice;
        this.collectButton = collectButton;
    }

    public void prepare(
            CashDispensingPlan plan,
            String transactionReference,
            boolean french,
            BiFunction<BigDecimal, String, String> formatter
    ) {
        clear();

        this.french = french;

        title.setText(tr(
                "Préparation de vos billets",
                "Preparing your banknotes"
        ));

        amount.setText(formatter.apply(
                plan.amount(),
                plan.currency()
        ));

        int count = plan.totalNotes();

        noteCount.setText(count == 1
                ? tr("1 billet", "1 banknote")
                : count + tr(" billets", " banknotes"));

        reference.setText(
                tr("Référence : ", "Reference: ")
                + transactionReference
        );

        notice.setText(tr(
                "Distribution virtuelle en cours...",
                "Virtual cash dispensing in progress..."
        ));

        // Render at most three stylized notes, regardless of the
        // transaction size. The denomination list shows exact counts.
        int renderedNotes = 0;

        for (var bundle : plan.bundles()) {

            String denomination = formatter.apply(
                    BigDecimal.valueOf(bundle.denomination()),
                    plan.currency()
            );

            Label chip = new Label(
                    bundle.quantity() + " × " + denomination
            );

            chip.getStyleClass().add("wd-denomination");
            denominations.getChildren().add(chip);

            for (int i = 0;
                    i < bundle.quantity() && renderedNotes < 3;
                    i++) {

                Label note = new Label(
                        "SMART BANK / SIMULATION\n" + denomination
                );

                note.setTextAlignment(TextAlignment.CENTER);
                note.getStyleClass().add("wd-banknote");

                note.getStyleClass().add(
                        "USD".equals(plan.currency())
                        ? "wd-banknote-usd"
                        : "wd-banknote-cdf"
                );

                note.setTranslateX(renderedNotes * 4.0);
                note.setTranslateY(renderedNotes * 6.0);

                cashStack.getChildren().add(note);

                renderedNotes++;
            }
        }

        collectButton.setText(tr(
                "Récupérer mes billets",
                "Collect my banknotes"
        ));

        collectButton.setDisable(true);

        cashStack.setOpacity(0);
        cashStack.setTranslateY(-34);

        show(visual, true);
        show(collectButton, true);
        show(card, true);
    }

    public void animate(Runnable onReady) {

        stopAnimation();

        TranslateTransition translate =
                new TranslateTransition(
                        Duration.millis(1050),
                        cashStack
                );

        translate.setFromY(-34);
        translate.setToY(0);

        FadeTransition fade =
                new FadeTransition(
                        Duration.millis(850),
                        cashStack
                );

        fade.setFromValue(0);
        fade.setToValue(1);

        animation = new ParallelTransition(
                translate,
                fade
        );

        animation.setOnFinished(event -> {
            animation = null;
            onReady.run();
        });

        animation.play();
    }

    public void showReady() {

        title.setText(tr(
                "Veuillez récupérer vos billets",
                "Please collect your banknotes"
        ));

        notice.setText(tr(
                "Les espèces virtuelles sont disponibles.",
                "Your virtual cash is ready."
        ));

        collectButton.setDisable(false);
    }

    public void showCollected() {

        title.setText(tr(
                "Billets récupérés",
                "Banknotes collected"
        ));

        notice.setText(tr(
                "Transaction terminée. Vous pouvez effectuer "
                + "une nouvelle opération ou terminer votre session.",
                "Transaction complete. You may start another "
                + "transaction or end your session."
        ));

        stopAnimation();

        cashStack.getChildren().clear();

        collectButton.setDisable(true);
        show(collectButton, false);
        show(visual, false);
    }

    public void clear() {

        stopAnimation();

        cashStack.getChildren().clear();
        denominations.getChildren().clear();

        cashStack.setOpacity(1);
        cashStack.setTranslateY(0);

        title.setText("");
        amount.setText("");
        noteCount.setText("");
        reference.setText("");
        notice.setText("");

        collectButton.setDisable(true);

        show(collectButton, false);
        show(visual, false);
        show(card, false);
    }

    private void stopAnimation() {

        if (animation != null) {

            animation.setOnFinished(null);
            animation.stop();
            animation = null;
        }
    }

    private static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private String tr(String fr, String en) {
        return french ? fr : en;
    }
}
