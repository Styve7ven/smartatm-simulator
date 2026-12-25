/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.smartatm.desktop.dto;

/**
 *
 * @author styve-ndabo
 */
public record WithdrawalReconciliationResult(

        String status,

        TransactionDto transaction

) {

    public boolean isCompleted() {
        return "COMPLETED".equals(status);
    }

    public boolean isNotExecuted() {
        return "NOT_EXECUTED".equals(status);
    }

    public boolean isUnresolved() {
        return "UNRESOLVED".equals(status);
    }

    public boolean isResolved() {
        return isCompleted() || isNotExecuted();
    }
}