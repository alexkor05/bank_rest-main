package com.example.bankcards.exception;

public class CardBlockException extends RuntimeException{
    private final long cardId;
    public CardBlockException(long cardId) {
        super("You can only block an active card.");
        this.cardId = cardId;
    }

    public long getCardId() {
        return cardId;
    }
}
