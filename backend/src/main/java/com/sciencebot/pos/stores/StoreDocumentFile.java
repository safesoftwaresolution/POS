package com.sciencebot.pos.stores;

/** Content of a KYC document, read from private storage. */
public record StoreDocumentFile(byte[] content, String contentType, String filename) {}
