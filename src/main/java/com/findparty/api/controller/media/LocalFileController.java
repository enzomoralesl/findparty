package com.findparty.api.controller.media;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;

import com.findparty.api.service.media.LocalStorageService;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Só no storage local (dev): recebe o PUT da "URL assinada". Fica fora do prefixo /api/v1 (ver WebConfig).
 * Em produção o upload vai direto para o S3.
 */
@Hidden
@RestController
@ConditionalOnProperty(name = "app.storage.type", havingValue = "local", matchIfMissing = true)
public class LocalFileController {

    private final LocalStorageService storage;

    public LocalFileController(LocalStorageService storage) {
        this.storage = storage;
    }

    @PutMapping("/files/upload")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void upload(@RequestParam String key,
                       @RequestParam long expires,
                       @RequestParam long size,
                       @RequestParam String sig,
                       @RequestHeader(HttpHeaders.CONTENT_TYPE) String contentType,
                       HttpServletRequest request) throws IOException {
        storage.storeSigned(key, expires, size, sig, contentType, request.getInputStream());
    }
}
