package com.bracco.ledgerflow.marketdata.provider.b3;

import com.google.auth.ServiceAccountSigner;
import com.google.cloud.iam.credentials.v1.IamCredentialsClient;
import com.google.cloud.iam.credentials.v1.SignBlobRequest;
import com.google.protobuf.ByteString;

public class IamCredentialsUrlSigner implements ServiceAccountSigner {

    private final IamCredentialsClient client;
    private final String serviceAccountEmail;

    public IamCredentialsUrlSigner(IamCredentialsClient client, String serviceAccountEmail) {
        this.client = client;
        this.serviceAccountEmail = serviceAccountEmail;
    }

    @Override
    public String getAccount() {
        return serviceAccountEmail;
    }

    @Override
    public byte[] sign(byte[] toSign) {
        try {
            SignBlobRequest request = SignBlobRequest.newBuilder()
                    .setName("projects/-/serviceAccounts/" + serviceAccountEmail)
                    .setPayload(ByteString.copyFrom(toSign))
                    .build();
            return client.signBlob(request).getSignedBlob().toByteArray();
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to sign the Cloud Storage upload URL", exception);
        }
    }
}
