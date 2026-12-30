package com.bracco.ledgerflow.marketdata.provider.b3;

import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.HttpMethod;
import com.google.cloud.storage.Storage;
import com.google.auth.ServiceAccountSigner;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.io.InputStream;
import java.net.URL;
import java.nio.channels.Channels;
import java.util.concurrent.TimeUnit;

@Service
@ConditionalOnProperty(prefix = "app.market-data.cotahist", name = "async-enabled", havingValue = "true")
public class CotahistGcsStorage {

    private final Storage storage;
    private final ObjectProvider<ServiceAccountSigner> signerProvider;

    public CotahistGcsStorage(Storage storage, ObjectProvider<ServiceAccountSigner> signerProvider) {
        this.storage = storage;
        this.signerProvider = signerProvider;
    }

    public URL createSignedUploadUrl(String bucket, String objectName, String contentType,
            long ttlMinutes, long maxFileBytes) {
        BlobInfo blobInfo = BlobInfo.newBuilder(bucket, objectName)
                .setContentType(contentType)
                .build();
        ServiceAccountSigner signer = signerProvider.getIfAvailable();
        if (signer == null) {
            throw new IllegalStateException("Signed URL generation is available only on the Market Data API service");
        }
        return storage.signUrl(blobInfo, ttlMinutes, TimeUnit.MINUTES,
                Storage.SignUrlOption.withV4Signature(),
                Storage.SignUrlOption.httpMethod(HttpMethod.PUT),
                Storage.SignUrlOption.withContentType(),
                Storage.SignUrlOption.withExtHeaders(java.util.Map.of(
                        "x-goog-content-length-range", "1," + maxFileBytes)),
                Storage.SignUrlOption.withQueryParams(java.util.Map.of("ifGenerationMatch", "0")),
                Storage.SignUrlOption.signWith(signer));
    }

    public Blob find(String bucket, String objectName) {
        return storage.get(BlobId.of(bucket, objectName));
    }

    public InputStream open(String bucket, String objectName, long generation) {
        Blob blob = storage.get(BlobId.of(bucket, objectName, generation));
        if (blob == null) {
            throw new IllegalStateException("COTAHIST object version was not found in Cloud Storage");
        }
        return Channels.newInputStream(storage.reader(blob.getBlobId()));
    }
}
