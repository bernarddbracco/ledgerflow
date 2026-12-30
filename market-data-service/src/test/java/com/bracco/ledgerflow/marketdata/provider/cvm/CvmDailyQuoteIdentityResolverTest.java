package com.bracco.ledgerflow.marketdata.provider.cvm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class CvmDailyQuoteIdentityResolverTest {

    @Mock private JdbcTemplate jdbc;
    @InjectMocks private CvmDailyQuoteIdentityResolver resolver;

    @Test
    void resolvesSubclassByOfficialSubclassIdAndParentCnpjs() {
        CvmDailyFundQuote quote = new CvmDailyFundQuote(
                "12345678000270", "12345678000199", "SUB-01",
                LocalDate.parse("2026-12-02"), new java.math.BigDecimal("1.2350"),
                null, null, null, null, true);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(Map.of(
                "entity_id", "SUB-01",
                "id_registro_fundo", "FUND-REG-1",
                "id_registro_classe", "CLASS-REG-9",
                "id_subclasse", "SUB-01",
                "cnpj_classe", "12345678000270",
                "cnpj_fundo", "12345678000199",
                "name", "Subclasse A")));

        var identity = resolver.resolve(quote);

        assertThat(identity.entityType()).isEqualTo("SUBCLASS");
        assertThat(identity.entityId()).isEqualTo("SUB-01");
        assertThat(identity.identifierType()).isEqualTo("CVM_SUBCLASS");
        assertThat(identity.fundRegistrationId()).isEqualTo("FUND-REG-1");
        assertThat(identity.classRegistrationId()).isEqualTo("CLASS-REG-9");
        assertThat(identity.canonicalKey()).isEqualTo("BR:CVM:SUBCLASS:SUB-01");
    }

    @Test
    void refusesToAssociateQuoteWhenCnpjMatchesMultipleFundRegistrations() {
        CvmDailyFundQuote quote = new CvmDailyFundQuote(
                "12345678000199", "12345678000199", null,
                LocalDate.parse("2026-12-02"), new java.math.BigDecimal("1.2350"),
                null, null, null, null, false);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
                Map.of("entity_id", "FUND-REG-1", "id_registro_fundo", "FUND-REG-1",
                        "cnpj_fundo", "12345678000199", "name", "Fundo A"),
                Map.of("entity_id", "FUND-REG-2", "id_registro_fundo", "FUND-REG-2",
                        "cnpj_fundo", "12345678000199", "name", "Fundo B")));

        assertThatThrownBy(() -> resolver.resolve(quote))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("matches multiple official registrations");
    }
}
