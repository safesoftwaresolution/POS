package com.sciencebot.pos.purchaseimports;

/** Raw bytes of one invoice photo. The type is detected from the content, never from the client. */
public record InvoicePhoto(byte[] content) {}
