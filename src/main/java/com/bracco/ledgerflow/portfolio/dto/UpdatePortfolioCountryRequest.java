package com.bracco.ledgerflow.portfolio.dto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
public record UpdatePortfolioCountryRequest(@NotBlank @Pattern(regexp = "[A-Za-z]{2}") String countryCode) {}
