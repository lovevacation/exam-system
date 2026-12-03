package com.lazy.examsystem.question.web;

import com.lazy.examsystem.question.persistence.QuestionRows.Attachment;
import java.nio.charset.StandardCharsets;
import org.springframework.http.*;

/** 统一构造题库附件的下载响应。 */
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
