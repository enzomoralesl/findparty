package com.findparty.api.controller.media;

import jakarta.validation.Valid;

import com.findparty.api.dto.request.media.PresignUploadRequest;
import com.findparty.api.dto.response.media.PresignUploadResponse;
import com.findparty.api.security.AuthenticatedUser;
import com.findparty.api.security.CurrentUser;
import com.findparty.api.service.media.MediaService;
import com.findparty.api.service.user.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/uploads")
@Tag(name = "Uploads")
public class UploadController {

    private final MediaService mediaService;
    private final CurrentUserService currentUser;

    public UploadController(MediaService mediaService, CurrentUserService currentUser) {
        this.mediaService = mediaService;
        this.currentUser = currentUser;
    }

    @PostMapping("/presign")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Gera URL assinada para upload direto de imagem (jpeg/png/webp)")
    public PresignUploadResponse presign(@CurrentUser AuthenticatedUser me, @Valid @RequestBody PresignUploadRequest request) {
        return mediaService.presign(currentUser.require(me), request);
    }
}
