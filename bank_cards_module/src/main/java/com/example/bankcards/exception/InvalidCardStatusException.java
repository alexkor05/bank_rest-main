package com.example.bankcards.exception;

import com.example.bankcards.entity.Status;

public class InvalidCardStatusException extends RuntimeException{
    private final long cardId;
    private final Status cardStatus;
    public InvalidCardStatusException(long cardId, Status cardStatus) {
        super("The card is %s".formatted(cardStatus));
        this.cardId = cardId;
        this.cardStatus = cardStatus;
    }

    public long getCardId() {
        return cardId;
    }

    public Status getCardStatus() {
        return cardStatus;
    }
}
