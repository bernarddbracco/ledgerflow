package com.bracco.ledgerflow.transfer;

public record TransferResult(Transfer transfer, boolean replayed) {
}
