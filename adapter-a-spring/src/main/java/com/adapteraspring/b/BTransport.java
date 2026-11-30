package com.adapteraspring.b;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@ConditionalOnProperty(name="transport", havingValue="rest", matchIfMissing=true)
public interface BTransport {
    BResponse send(BRequest request, String faultHeader) throws BTransientException, BRejectedException;
}
