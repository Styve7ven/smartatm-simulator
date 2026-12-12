/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.navigation;

import com.smartatm.desktop.context.ApplicationContext;
import com.smartatm.desktop.session.SessionSnapshot;

/**
 *
 * @author styve-ndabo
 */
public interface ScreenController {

    default void configure(
            ApplicationContext context,
            NavigationManager navigation
    ) {
    }

    default void onEnter() {
    }

    default void onExit() {
    }

    default void onSessionUpdate(
            SessionSnapshot snapshot
    ) {
    }
}
