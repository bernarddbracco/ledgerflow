package com.bracco.ledgerflow.marketdata.provider.cvm;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Resolves a daily NAV row to the official CVM registration identity.
 * CNPJ is used only as a matching attribute; a match must be unique for the observation date.
 */
@Service
public class CvmDailyQuoteIdentityResolver {

    private final JdbcTemplate jdbc;

    public CvmDailyQuoteIdentityResolver(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public RegisteredIdentity resolve(CvmDailyFundQuote quote) {
        List<Map<String, Object>> matches = switch (quote.entityType()) {
            case "FUND" -> resolveFund(quote);
            case "CLASS" -> resolveClass(quote);
            case "SUBCLASS" -> resolveSubclass(quote);
            default -> throw new IllegalArgumentException("Unsupported CVM daily entity type: " + quote.entityType());
        };
        if (matches.isEmpty()) {
            throw new IllegalStateException("CVM daily observation has no matching official catalogue registration: "
                    + quote.entityType() + "/" + quote.externalIdentifier());
        }
        if (matches.size() != 1) {
            throw new IllegalStateException("CVM daily observation matches multiple official registrations; "
                    + "price was not associated: " + quote.entityType() + "/" + quote.externalIdentifier());
        }
        Map<String, Object> row = matches.getFirst();
        return new RegisteredIdentity(
                quote.entityType(),
                text(row, "entity_id"),
                nullableText(row, "id_registro_fundo"),
                nullableText(row, "id_registro_classe"),
                nullableText(row, "id_subclasse"),
                nullableText(row, "cnpj_fundo"),
                nullableText(row, "cnpj_classe"),
                text(row, "name"));
    }

    private List<Map<String, Object>> resolveFund(CvmDailyFundQuote quote) {
        return jdbc.queryForList("""
                SELECT f.id_registro_fundo AS entity_id,
                       f.id_registro_fundo,
                       f.cnpj_fundo,
                       f.denominacao_social AS name
                  FROM cvm_funds f
                 WHERE f.cnpj_fundo = ?
                   AND (f.data_registro IS NULL OR f.data_registro <= ?)
                   AND (f.data_cancelamento IS NULL OR f.data_cancelamento >= ?)
                   AND (f.data_inicio_situacao IS NULL OR f.data_inicio_situacao <= ?)
                """, quote.cnpj(), quote.referenceDate(), quote.referenceDate(), quote.referenceDate());
    }

    private List<Map<String, Object>> resolveClass(CvmDailyFundQuote quote) {
        return jdbc.queryForList("""
                SELECT c.id_registro_classe AS entity_id,
                       c.id_registro_fundo,
                       c.id_registro_classe,
                       c.cnpj_classe,
                       f.cnpj_fundo,
                       c.denominacao_social AS name
                  FROM cvm_fund_classes c
                  JOIN cvm_funds f ON f.id_registro_fundo = c.id_registro_fundo
                 WHERE c.cnpj_classe = ?
                   AND f.cnpj_fundo = ?
                   AND (c.data_registro IS NULL OR c.data_registro <= ?)
                   AND (c.data_inicio_situacao IS NULL OR c.data_inicio_situacao <= ?)
                """, quote.cnpj(), quote.fundCnpj(), quote.referenceDate(), quote.referenceDate());
    }

    private List<Map<String, Object>> resolveSubclass(CvmDailyFundQuote quote) {
        return jdbc.queryForList("""
                SELECT s.id_subclasse AS entity_id,
                       c.id_registro_fundo,
                       c.id_registro_classe,
                       s.id_subclasse,
                       c.cnpj_classe,
                       f.cnpj_fundo,
                       s.denominacao_social AS name
                  FROM cvm_fund_subclasses s
                  JOIN cvm_fund_classes c ON c.id_registro_classe = s.id_registro_classe
                  JOIN cvm_funds f ON f.id_registro_fundo = c.id_registro_fundo
                 WHERE s.id_subclasse = ?
                   AND c.cnpj_classe = ?
                   AND f.cnpj_fundo = ?
                   AND (s.data_constituicao IS NULL OR s.data_constituicao <= ?)
                   AND (s.data_inicio IS NULL OR s.data_inicio <= ?)
                   AND (s.data_inicio_situacao IS NULL OR s.data_inicio_situacao <= ?)
                """, quote.subclassId(), quote.cnpj(), quote.fundCnpj(),
                quote.referenceDate(), quote.referenceDate(), quote.referenceDate());
    }

    private String text(Map<String, Object> row, String key) {
        String value = nullableText(row, key);
        if (value == null || value.isBlank()) throw new IllegalStateException("CVM catalogue row missing " + key);
        return value;
    }

    private String nullableText(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? null : value.toString().trim();
    }

    public record RegisteredIdentity(
            String entityType,
            String entityId,
            String fundRegistrationId,
            String classRegistrationId,
            String subclassId,
            String fundCnpj,
            String classCnpj,
            String name) {

        public String identifierType() {
            return switch (entityType) {
                case "FUND" -> "CVM_FUND_REGISTRATION";
                case "CLASS" -> "CVM_CLASS_REGISTRATION";
                case "SUBCLASS" -> "CVM_SUBCLASS";
                default -> throw new IllegalStateException("Unsupported CVM entity type: " + entityType);
            };
        }

        public String canonicalKey() {
            return "BR:CVM:" + entityType + ":" + entityId;
        }

        public String instrumentType() {
            return "FUND".equals(entityType) ? "FUND" : "FUND_CLASS";
        }
    }
}
