package com.lazy.examsystem.persistence;

public final class SpaceRows {
  private SpaceRows() {}

  public enum Status {
    ACTIVE,
    DISABLED,
    DELETED
  }

  public record Space(
      String id,
      String orgId,
      String name,
      String description,
      Status status,
      boolean publicRead,
      long revision) {}

  public record Directory(
      String id, String orgId, String spaceId, String parentId, String name, long revision) {}

  public record Resource(String id, String orgId, String type, String stage, boolean available) {}

  public record Ref(
      String id, String orgId, String spaceId, String directoryId, String resourceId) {}

  public record RefView(
      String id, String directoryId, String resourceId, String type, String title) {}
}
