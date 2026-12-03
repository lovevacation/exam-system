package com.lazy.examsystem.question.persistence;

import com.lazy.examsystem.question.persistence.QuestionRows.*;
import java.util.List;

/** Immutable version and attachment reads used by paper assembly inside its transaction. */
public interface QuestionCatalog {
  String body(String org, String question, String id);

  Head head(String org, String id);

  Version version(String org, String question, String id);

  List<Summary> list(
      String org,
      List<String> spaceIds,
      String directory,
      String type,
      String state,
      String difficulty,
      String tag,
      String query,
      List<String> requiredTags,
      String after,
      int limit);

  Attachment attachment(String org, String id);

  List<Link> versionLinks(String org, String version);
}
