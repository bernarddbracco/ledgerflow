package com.bracco.ledgerflow.common;

import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.bracco.ledgerflow.bond.BondNotFoundException;
import com.bracco.ledgerflow.bond.BondCouponNotFoundException;
import com.bracco.ledgerflow.account.AccountAlreadyExistsException;
import com.bracco.ledgerflow.account.AccountNotFoundException;
import com.bracco.ledgerflow.transfer.InsufficientFundsException;
import com.bracco.ledgerflow.investment.InsufficientPositionException;
import com.bracco.ledgerflow.investment.ShortSellingConfirmationRequiredException;
import com.bracco.ledgerflow.investment.InvestmentLotNotFoundException;
import com.bracco.ledgerflow.investment.InstrumentInactiveException;
import com.bracco.ledgerflow.investment.InvestmentTransactionNotFoundException;
import com.bracco.ledgerflow.investment.InvestmentTransactionRevisionConflictException;
import com.bracco.ledgerflow.instrument.InstrumentAlreadyExistsException;
import com.bracco.ledgerflow.instrument.InstrumentHasPositionsException;
import com.bracco.ledgerflow.instrument.InstrumentNotFoundException;
import com.bracco.ledgerflow.instrument.InstrumentSharedException;
import com.bracco.ledgerflow.investor.InvestorAlreadyExistsException;
import com.bracco.ledgerflow.investor.InvestorArchivedException;
import com.bracco.ledgerflow.investor.InvestorNotFoundException;
import com.bracco.ledgerflow.instrument.InstrumentPriceAlreadyExistsException;
import com.bracco.ledgerflow.instrument.InstrumentPriceNotFoundException;
import com.bracco.ledgerflow.instrument.InstrumentPriceNotEditableException;
import com.bracco.ledgerflow.portfolio.PortfolioAlreadyExistsException;
import com.bracco.ledgerflow.portfolio.PortfolioArchivedException;
import com.bracco.ledgerflow.portfolio.PortfolioNotFoundException;
import com.bracco.ledgerflow.portfolio.PortfolioCashLedgerEntryNotFoundException;
import com.bracco.ledgerflow.transfer.IdempotencyConflictException;
import com.bracco.ledgerflow.user.DuplicateEmailException;
import com.bracco.ledgerflow.user.EmailDeliveryException;
import com.bracco.ledgerflow.user.EmailNotVerifiedException;
import com.bracco.ledgerflow.user.InvalidCredentialsException;
import com.bracco.ledgerflow.user.InvalidVerificationTokenException;

import jakarta.servlet.http.HttpServletRequest;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(EmailDeliveryException.class)
    public ResponseEntity<ApiError> handleEmailDelivery(
            EmailDeliveryException exception,
            HttpServletRequest request) {
        return buildError(
                HttpStatus.BAD_GATEWAY,
                "Unable to send email",
                request.getRequestURI()
        );
    }

    @ExceptionHandler(DuplicateEmailException.class)
    public ResponseEntity<ApiError> handleDuplicateEmail(
            DuplicateEmailException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ApiError> handleInvalidCredentials(
            InvalidCredentialsException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.UNAUTHORIZED, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(EmailNotVerifiedException.class)
    public ResponseEntity<ApiError> handleEmailNotVerified(
            EmailNotVerifiedException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.FORBIDDEN, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InvalidVerificationTokenException.class)
    public ResponseEntity<ApiError> handleInvalidVerificationToken(
            InvalidVerificationTokenException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.BAD_REQUEST, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(PortfolioAlreadyExistsException.class)
    public ResponseEntity<ApiError> handleDuplicatePortfolio(
            PortfolioAlreadyExistsException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(PortfolioArchivedException.class)
    public ResponseEntity<ApiError> handleArchivedPortfolio(
            PortfolioArchivedException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(PortfolioCashLedgerEntryNotFoundException.class)
    public ResponseEntity<ApiError> handlePortfolioCashLedgerEntryNotFound(
            PortfolioCashLedgerEntryNotFoundException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.NOT_FOUND, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(PortfolioNotFoundException.class)
    public ResponseEntity<ApiError> handlePortfolioNotFound(
            PortfolioNotFoundException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.NOT_FOUND, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(BondCouponNotFoundException.class)
    public ResponseEntity<ApiError> handleBondCouponNotFound(
            BondCouponNotFoundException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.NOT_FOUND, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(BondNotFoundException.class)
    public ResponseEntity<ApiError> handleBondNotFound(
            BondNotFoundException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.NOT_FOUND, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InstrumentAlreadyExistsException.class)
    public ResponseEntity<ApiError> handleDuplicateInstrument(
            InstrumentAlreadyExistsException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InstrumentSharedException.class)
    public ResponseEntity<ApiError> handleSharedInstrument(
            InstrumentSharedException exception, HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InstrumentHasPositionsException.class)
    public ResponseEntity<ApiError> handleInstrumentHasPositions(
            InstrumentHasPositionsException exception, HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InvestorAlreadyExistsException.class)
    public ResponseEntity<ApiError> handleDuplicateInvestor(
            InvestorAlreadyExistsException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InvestorNotFoundException.class)
    public ResponseEntity<ApiError> handleInvestorNotFound(
            InvestorNotFoundException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.NOT_FOUND, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InvestorArchivedException.class)
    public ResponseEntity<ApiError> handleArchivedInvestor(
            InvestorArchivedException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InstrumentPriceAlreadyExistsException.class)
    public ResponseEntity<ApiError> handleDuplicateInstrumentPrice(
            InstrumentPriceAlreadyExistsException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InstrumentPriceNotEditableException.class)
    public ResponseEntity<ApiError> handleInstrumentPriceNotEditable(
            InstrumentPriceNotEditableException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InstrumentPriceNotFoundException.class)
    public ResponseEntity<ApiError> handleInstrumentPriceNotFound(
            InstrumentPriceNotFoundException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.NOT_FOUND, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InstrumentNotFoundException.class)
    public ResponseEntity<ApiError> handleInstrumentNotFound(
            InstrumentNotFoundException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.NOT_FOUND, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(AccountAlreadyExistsException.class)
    public ResponseEntity<ApiError> handleDuplicateAccount(
            AccountAlreadyExistsException exception,
            HttpServletRequest request) {

        return buildError(
                HttpStatus.CONFLICT,
                exception.getMessage(),
                request.getRequestURI()
        );
    }

    @ExceptionHandler(AccountNotFoundException.class)
    public ResponseEntity<ApiError> handleAccountNotFound(
            AccountNotFoundException exception,
            HttpServletRequest request) {

        return buildError(
                HttpStatus.NOT_FOUND,
                exception.getMessage(),
                request.getRequestURI()
        );
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgument(
            IllegalArgumentException exception,
            HttpServletRequest request) {

        return buildError(
                HttpStatus.BAD_REQUEST,
                exception.getMessage(),
                request.getRequestURI()
        );
    }

    @ExceptionHandler(InvestmentLotNotFoundException.class)
    public ResponseEntity<ApiError> handleInvestmentLotNotFound(
            InvestmentLotNotFoundException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.NOT_FOUND, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(com.bracco.ledgerflow.investment.DependentInvestmentTransactionsException.class)
    public ResponseEntity<java.util.Map<String, Object>> handleDependentInvestmentTransactions(
            com.bracco.ledgerflow.investment.DependentInvestmentTransactionsException exception,
            HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(java.util.Map.of(
                "timestamp", Instant.now(),
                "status", HttpStatus.CONFLICT.value(),
                "title", "Later investment operations require confirmation",
                "message", exception.getMessage(),
                "dependentTransactions", exception.getDependentTransactions(),
                "path", request.getRequestURI()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiError> handleIllegalState(
            IllegalStateException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InvestmentTransactionRevisionConflictException.class)
    public ResponseEntity<ApiError> handleInvestmentTransactionRevisionConflict(
            InvestmentTransactionRevisionConflictException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InvestmentTransactionNotFoundException.class)
    public ResponseEntity<ApiError> handleInvestmentTransactionNotFound(
            InvestmentTransactionNotFoundException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.NOT_FOUND, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InstrumentInactiveException.class)
    public ResponseEntity<ApiError> handleInactiveInstrument(
            InstrumentInactiveException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(ShortSellingConfirmationRequiredException.class)
    public ResponseEntity<ShortSellingConfirmationRequiredResponse> handleShortSellingConfirmation(
            ShortSellingConfirmationRequiredException exception,
            HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ShortSellingConfirmationRequiredResponse(
                Instant.now(),
                HttpStatus.CONFLICT.value(),
                exception.getMessage(),
                exception.getAvailableQuantity().toPlainString(),
                exception.getRequestedQuantity().toPlainString(),
                exception.getShortQuantity().toPlainString(),
                request.getRequestURI()));
    }

    @ExceptionHandler(InsufficientPositionException.class)
    public ResponseEntity<ApiError> handleInsufficientPosition(
            InsufficientPositionException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.UNPROCESSABLE_ENTITY, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ApiError> handleIdempotencyConflict(
            IdempotencyConflictException exception,
            HttpServletRequest request) {
        return buildError(HttpStatus.CONFLICT, exception.getMessage(), request.getRequestURI());
    }

    @ExceptionHandler(InsufficientFundsException.class)
    public ResponseEntity<ApiError> handleInsufficientFunds(
            InsufficientFundsException exception,
            HttpServletRequest request) {

        return buildError(
                HttpStatus.UNPROCESSABLE_ENTITY,
                exception.getMessage(),
                request.getRequestURI()
        );
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {

        String message = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .findFirst()
                .map(error -> error.getField() + ": "
                        + error.getDefaultMessage())
                .orElse("Invalid request");

        return buildError(
                HttpStatus.BAD_REQUEST,
                message,
                request.getRequestURI()
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableRequest(
            HttpMessageNotReadableException exception,
            HttpServletRequest request) {

        return buildError(
                HttpStatus.BAD_REQUEST,
                "Invalid request body",
                request.getRequestURI()
        );
    }

    private ResponseEntity<ApiError> buildError(
            HttpStatus status,
            String message,
            String path) {

        ApiError error = new ApiError(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                path
        );

        return ResponseEntity.status(status).body(error);
    }
}
