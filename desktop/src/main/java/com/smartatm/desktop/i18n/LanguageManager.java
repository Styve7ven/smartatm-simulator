/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.i18n;

import java.util.Objects;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleObjectProperty;

/**
 *
 * @author styve-ndabo
 */
public final class LanguageManager {

    private final ObjectProperty<Language> language =
            new SimpleObjectProperty<>(
                    Language.FRENCH
            );

    public Language getLanguage() {
        return language.get();
    }

    public void setLanguage(Language value) {
        language.set(Objects.requireNonNull(value));
    }

    public boolean isFrench() {
        return getLanguage() == Language.FRENCH;
    }

    public ReadOnlyObjectProperty<Language> languageProperty() {
        return language;
    }

    public String translate(
            String french,
            String english
    ) {
        return isFrench() ? french : english;
    }
}
