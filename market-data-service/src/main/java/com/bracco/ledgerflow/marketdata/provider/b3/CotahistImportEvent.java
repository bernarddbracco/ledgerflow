package com.bracco.ledgerflow.marketdata.provider.b3;

public record CotahistImportEvent(
        int schemaVersion,
        String importRunId,
        String bucket,
        String objectName,
        long generation,
        String crc32c,
        String fileName,
        String contentType,
        long sizeBytes) {
}
