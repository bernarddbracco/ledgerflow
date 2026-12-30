package com.bracco.ledgerflow.marketdata.provider.b3;

import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.HttpMethod;
import com.google.cloud.storage.Storage;
import org.springframework.stereotype.Service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.io.InputStream;
import java.net.URL;
import java.nio.channels.Channels;
import java.util.concurrent.TimeUnit;

@Service
@ConditionalOnProperty(prefix = "app.market-data.cotahist", name = "async-enabled", havingValue = "true")
public class CotahistGcsStorage {

    private final Storage storage;

    public CotahistGcsStorage(Storage storage) {
        this.storage = storage;
    }

    public URL createSignedUploadUrl(String bucket, String objectName, String contentType, long ttlMinutes) {
        BlobInfo blobInfo = BlobInfo.newBuilder(bucket, objectName)
                .setContentType(contentType)
                .build();
        return storage.signUrl(blobInfo, ttlMinutes, TimeUnit.MINUTES,
                Storage.SignUrlOption.withV4Signature(),
                Storage.SignUrlOption.httpMethod(HttpMethod.PUT),
                Storage.SignUrlOption.withContentType());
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
