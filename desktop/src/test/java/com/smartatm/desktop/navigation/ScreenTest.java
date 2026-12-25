/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.navigation;

import java.util.EnumSet;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author styve-ndabo
 */
class ScreenTest {

    @Test
    void dashboardRequiresAuthentication() {

        assertTrue(
                Screen.DASHBOARD.requiresAuthentication()
        );
    }

    @Test
    void balanceRequiresAuthentication() {

        assertTrue(
                Screen.BALANCE.requiresAuthentication()
        );
    }

    @Test
    void allBankingScreensRequireAuthentication() {

        var protectedScreens = EnumSet.of(
                Screen.DASHBOARD,
                Screen.BALANCE,
                Screen.WITHDRAWAL,
                Screen.DEPOSIT,
                Screen.HISTORY,
                Screen.TRANSFER,
                Screen.CHANGE_PIN
        );

        for (Screen screen : Screen.values()) {

            assertEquals(
                    protectedScreens.contains(screen),
                    screen.requiresAuthentication(),
                    screen.name()
            );
        }
    }

    @Test
    void publicScreensDoNotRequireAuthentication() {

        var publicScreens = EnumSet.of(
                Screen.WELCOME,
                Screen.CARD_SELECTION,
                Screen.PIN_ENTRY,
                Screen.GOODBYE
        );

        for (Screen screen : publicScreens) {

            assertFalse(
                    screen.requiresAuthentication(),
                    screen.name()
            );
        }
    }

    @Test
    void balanceResourcePathIsCorrect() {

        assertEquals(
                "/com/smartatm/desktop/views/balance.fxml",
                Screen.BALANCE.getResourcePath()
        );
    }

    @Test
    void implementedFxmlResourcesExist() {

        var implementedScreens = EnumSet.of(
                Screen.WELCOME,
                Screen.CARD_SELECTION,
                Screen.PIN_ENTRY,
                Screen.DASHBOARD,
                Screen.BALANCE,
                Screen.WITHDRAWAL,
                Screen.HISTORY
        );

        for (Screen screen : implementedScreens) {

            assertNotNull(
                    ScreenTest.class.getResource(
                            screen.getResourcePath()
                    ),
                    "Missing FXML: " + screen.name()
            );
        }
    }
    
    @Test
    void historyResourcePathIsCorrect() {

        assertEquals(
                "/com/smartatm/desktop/views/history.fxml",
                Screen.HISTORY.getResourcePath()
        );
    }
}