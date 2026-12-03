package com.lazy.examsystem.exam.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.exam.model.ExamModel;
import com.lazy.examsystem.identity.cache.RedisReadCache;
import com.lazy.examsystem.paper.model.PaperSnapshotModel.View;
import com.lazy.examsystem.paper.service.PaperSnapshotStore;
import com.lazy.examsystem.persistence.SpaceMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import org.springframework.stereotype.Component;

/** 按考试缓存冻结卷面的题面投影，服务端每次先核验资源可用性。 */
@Component
public class ExamSnapshotReads {
  private final SpaceMapper spaces;
  private final PaperSnapshotStore snapshots;
  private final RedisReadCache cache;
  private final Clock clock;

  public ExamSnapshotReads(
      SpaceMapper spaces, PaperSnapshotStore snapshots, RedisReadCache cache, Clock clock) {
    this.spaces = spaces;
    this.snapshots = snapshots;
    this.cache = cache;
    this.clock = clock;
  }

  void requireAvailable(ExamModel.Row exam) {
    var resource = spaces.resource(exam.orgId(), exam.snapshotId());
    require(
        resource != null
            && resource.available()
            && resource.type().equals("SNAPSHOT")
            && resource.stage().equals("BUSINESS"),
        404,
        "本场试卷不可用");
  }

  public View body(ExamModel.Row exam) {
    requireAvailable(exam);
    var org = exam.orgId();
    var snapshot = exam.snapshotId();
    var now = clock.instant();
    // 考后保留短窗口供自动结算复用。作答截止仍由考试服务单独校验。
    var close = exam.endAt().toInstant(ZoneOffset.UTC).plus(Duration.ofMinutes(5));
    var ttl = Duration.between(now, close);
    if (ttl.compareTo(Duration.ofMinutes(5)) > 0) ttl = Duration.ofMinutes(5);
    String key = "exam:" + org + ":" + exam.id() + ":" + snapshot;
    if (!exam.state().equals("PUBLISHED") || now.isBefore(exam.startAt().toInstant(ZoneOffset.UTC)))
      ttl = Duration.ZERO;
    return cache.read(key, View.class, () -> snapshots.publicView(org, snapshot), ttl);
  }
}
