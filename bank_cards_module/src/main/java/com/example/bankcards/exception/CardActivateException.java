package com.example.bankcards.exception;

public class CardActivateException extends RuntimeException{
    private long cardId;
    public CardActivateException(long cardId) {
        super("You can only activate a blocked card.");
        this.cardId = cardId;

    }

    public long getCardId() {
        return cardId;
    }
}
