package com.maahish.common.util;

import com.maahish.common.constants.AppConstants;


import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicLong;

public final class CodeGenerator {

    private static final AtomicLong PRODUCT_SEQ = new AtomicLong(10000);

    private CodeGenerator() {}

    public static String generateProductCode() {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyMMdd"));
        return AppConstants.PRODUCT_CODE_PREFIX + timestamp + PRODUCT_SEQ.incrementAndGet();
    }
}
