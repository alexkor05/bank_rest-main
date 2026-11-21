package com.example.bankcards.service;

import com.example.bankcards.dto.*;
import com.example.bankcards.entity.*;
import com.example.bankcards.exception.EntityNotFoundException;
import com.example.bankcards.exception.InsufficientFundsException;
import com.example.bankcards.exception.InvalidCardStatusException;
import com.example.bankcards.exception.UserNotOwnerProvidedCardException;
import com.example.bankcards.mapper.CardMapper;
import com.example.bankcards.outbox.dto.CardCreatedPayload;
import com.example.bankcards.outbox.dto.TransferCompletedPayload;
import com.example.bankcards.outbox.entity.AggregateType;
import com.example.bankcards.outbox.service.OutboxService;
import com.example.bankcards.repository.CardRepository;
import com.example.bankcards.repository.UserRepository;
import com.example.bankcards.security.UserPrincipal;

import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PostAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;


@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CardServiceImpl implements ICardService{

    private final CardRepository cardRepository;
    private final UserRepository userRepository;
    private final OutboxService outboxService;
    private final CardMapper cardMapper;
    private final CardSecurityService cardSecurityService;

    @Override
    @Transactional
    public CardDto createCard(CreateCardRequest createCardRequest) {
        Card card = cardMapper.toCard(createCardRequest);
        User user = userRepository.findById(createCardRequest.userId())
                .orElseThrow(() -> new EntityNotFoundException("User with Id = " + createCardRequest.userId() + " not found"));

        card.setUser(user);

        cardSecurityService.encrypt(card);

        Card createdCard = cardRepository.save(card);

        CardDto cardDto = cardMapper.toCardDto(createdCard);
        cardSecurityService.decrypt(cardDto);
        cardSecurityService.mask(cardDto);

        CardCreatedPayload payload = new CardCreatedPayload(
                createdCard.getId(),
                user.getId(),
                user.getEmail(),
                cardDto.getCardNumber()
        );

        outboxService.saveEvent(
                AggregateType.CARD,
                createdCard.getId(),
                EventType.CARD_CREATED,
                payload
        );
        return cardDto;
    }

    @Cacheable(value = "cards", key = "#id")
    @PostAuthorize("returnObject.userId == authentication.principal.id or hasAuthority('ADMIN')")
    @Override
    public CardDto findById(Long id) {
        Card card = cardRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Card with ID=" + id + " not found"));

        CardDto cardDto = cardMapper.toCardDto(card);

        cardSecurityService.decrypt(cardDto);
        cardSecurityService.mask(cardDto);

        return cardDto;

    }

    @Override
    @Transactional
    @CachePut(value = "cards", key = "#id")
    public CardDto updateCard(Long id, UpdateCardRequest updateCardRequest) {
        Card card = cardRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Card with ID=" + id + " not found"));
        card.setCardNumber(updateCardRequest.cardNumber());
        card.setStatus(updateCardRequest.status());
        card.setBalance(updateCardRequest.balance());
        card.setExpiryDate(updateCardRequest.expiryDate());
        cardSecurityService.encrypt(card);

        Card updatedCard = cardRepository.save(card);

        CardDto cardDto = cardMapper.toCardDto(updatedCard);

        cardSecurityService.decrypt(cardDto);
        cardSecurityService.mask(cardDto);

        return cardDto;
    }

    @Override
    @Transactional
    @CacheEvict(value = "cards", key = "#id")
    public void deleteCard(Long id) {
        Card card = cardRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Card with ID=" + id + " not found"));
        cardRepository.delete(card);
    }

    @Transactional
    @Override
    @Caching(evict = {
            @CacheEvict(value = "cards", key = "#transferRequest.fromCardId"),
            @CacheEvict(value = "cards", key = "#transferRequest.toCardId")
    })
    public void transfer(TransferRequest transferRequest) {

        Card fromCard = cardRepository.findById(transferRequest.fromCardId())
                .orElseThrow(() -> new EntityNotFoundException("Card with ID=" + transferRequest.fromCardId() + " not found"));

        Card toCard = cardRepository.findById(transferRequest.toCardId())
                .orElseThrow(() -> new EntityNotFoundException("Card with ID=" + transferRequest.toCardId() + " not found"));


        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        UserPrincipal userPrincipal = (UserPrincipal) authentication.getPrincipal();

        if(!userPrincipal.getId().equals(fromCard.getUser().getId())) {
            throw new UserNotOwnerProvidedCardException(
                    String.format("The user with ID = %s is not the owner of the provided card with ID = %s", userPrincipal.getId(), fromCard.getId()));
        }
        if(!userPrincipal.getId().equals(toCard.getUser().getId())) {
            throw new UserNotOwnerProvidedCardException(
                    String.format("The user with ID = %s is not the owner of the provided card with ID = %s", userPrincipal.getId(), toCard.getId()));
        }

        if(fromCard.getStatus() != Status.ACTIVE) {
            throw new InvalidCardStatusException(fromCard.getId(), fromCard.getStatus());
        }
        if(toCard.getStatus() != Status.ACTIVE) {
            throw new InvalidCardStatusException(fromCard.getId(), toCard.getStatus());
        }

        if(fromCard.getBalance().compareTo(transferRequest.amount()) < 0) {
            throw new InsufficientFundsException("Insufficient funds on the card balance");
        }

        toCard.setBalance(toCard.getBalance().add(transferRequest.amount()));
        fromCard.setBalance(fromCard.getBalance().subtract(transferRequest.amount()));

        CardDto toCardDto = cardMapper.toCardDto(toCard);
        cardSecurityService.decrypt(toCardDto);
        cardSecurityService.mask(toCardDto);

        CardDto fromCardDto = cardMapper.toCardDto(fromCard);
        cardSecurityService.decrypt(fromCardDto);
        cardSecurityService.mask(fromCardDto);


        TransferCompletedPayload payload = new TransferCompletedPayload(
                userPrincipal.getId(),
                fromCard.getId(),
                fromCardDto.getCardNumber(),
                toCard.getId(),
                toCardDto.getCardNumber(),
                userPrincipal.getUsername(),
                transferRequest.amount()
        );

        outboxService.saveEvent(
                AggregateType.CARD,
                fromCard.getId(),
                EventType.TRANSFER_COMPLETED,
                payload
        );
    }

    @Scheduled(cron = "0 1 0 * * *", zone = "Europe/Moscow")
    @Transactional
    public void expireOldCards(){
        List<Card> cards = cardRepository.findAllByExpiryDateBeforeAndStatusNot(LocalDate.now(), Status.EXPIRED);
        cards.forEach(c -> c.setStatus(Status.EXPIRED));
        cardRepository.saveAll(cards);
    }
}
