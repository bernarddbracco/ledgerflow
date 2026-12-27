package com.bracco.ledgerflow.marketdata.cvm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.bracco.ledgerflow.instrument.AssetClass;
import com.bracco.ledgerflow.instrument.InstrumentService;
import com.bracco.ledgerflow.instrument.InvestmentInstrumentRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CvmFundCatalogServiceTest {

    @Test
    void createsMissingClassesWithoutChangingExistingInstruments() {
        var parser = mock(CvmFundCatalogParser.class);
        var instruments = mock(InstrumentService.class);
        var repository = mock(InvestmentInstrumentRepository.class);
        byte[] archive = {1};
        when(parser.parse(archive)).thenReturn(List.of(
                new CvmFundCatalogParser.FundClass("CVM-00332266000131", "Existing"),
                new CvmFundCatalogParser.FundClass("CVM-00500000000100", "New fund")));
        when(repository.findByNormalizedCode("cvm-00332266000131"))
                .thenReturn(Optional.of(mock(com.bracco.ledgerflow.instrument.InvestmentInstrument.class)));
        var service = new CvmFundCatalogService(parser, instruments, repository, "unused");

        var result = service.importCatalog(archive);

        assertThat(result).isEqualTo(new CvmFundCatalogService.CatalogSyncResult(1, 1, 0));
        verify(instruments).create("CVM-00500000000100", "New fund",
                AssetClass.INVESTMENT_FUND, "BRL", null, null, null, null);
        verifyNoMoreInteractions(instruments);
    }
}
