package com.lazy.examsystem.question.web;

import com.lazy.examsystem.question.QuestionRows.Attachment;
import java.nio.charset.StandardCharsets;
import org.springframework.http.*;

public final class AttachmentResponse {
  private AttachmentResponse() {}

  public static ResponseEntity<byte[]> download(Attachment a) {
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(a.mimeType()))
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename(a.fileName(), StandardCharsets.UTF_8)
                .build()
                .toString())
        .header("X-Content-Type-Options", "nosniff")
        .cacheControl(CacheControl.noStore())
        .body(a.fileData());
  }
}
