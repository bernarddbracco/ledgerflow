package com.bracco.ledgerflow.bond;
import com.opengamma.strata.basics.ReferenceData;
import com.opengamma.strata.basics.date.HolidayCalendar;
import com.opengamma.strata.basics.date.HolidayCalendarId;
import java.time.LocalDate;
import java.util.Map;
public final class BusinessDayDateAdjuster {
    private static final Map<String, String> CALENDARS = Map.ofEntries(
            Map.entry("BR", "BRBD"), Map.entry("US", "USNY"), Map.entry("GB", "GBLO"),
            Map.entry("DE", "DEFR"), Map.entry("FR", "FRPA"), Map.entry("CH", "CHZU"),
            Map.entry("JP", "JPTO"), Map.entry("CA", "CATO"), Map.entry("MX", "MXMC"),
            Map.entry("AU", "AUSY"), Map.entry("NO", "NOOS"), Map.entry("NZ", "NZBD"));
    private BusinessDayDateAdjuster() {}
    public static String calendarIdForCountry(String countryCode) {
        String normalized = countryCode == null ? "" : countryCode.trim().toUpperCase();
        String id = CALENDARS.get(normalized);
        if (id == null) throw new IllegalArgumentException("No configured holiday calendar for portfolio country: " + normalized);
        return id;
    }
    public static LocalDate adjust(LocalDate contractualDate, String countryCode, String convention) {
        String id = calendarIdForCountry(countryCode);
        String normalized = BondPaymentScheduleGenerator.normalizeBusinessDayConvention(convention);
        if (normalized == null) throw new IllegalArgumentException("Configure the Bond business day convention before calculating adjusted dates");
        HolidayCalendar calendar = HolidayCalendarId.of(id).resolve(ReferenceData.standard());
        return switch (normalized) {
            case "FOLLOWING" -> calendar.nextOrSame(contractualDate);
            case "PRECEDING" -> calendar.previousOrSame(contractualDate);
            case "MODIFIED_FOLLOWING" -> {
                LocalDate following = calendar.nextOrSame(contractualDate);
                yield following.getMonth() == contractualDate.getMonth() ? following : calendar.previousOrSame(contractualDate);
            }
            default -> throw new IllegalArgumentException("Unsupported business day convention: " + convention);
        };
    }
}
