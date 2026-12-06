-- Exam System · MySQL 8.4 · Flyway V29 schema snapshot
-- Import only into an empty database for schema inspection or integration tooling.
-- Normal application startup uses Flyway migrations.

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;
DROP TABLE IF EXISTS `account`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `account` (
  `id` varchar(36) NOT NULL,
  `login_key` varchar(200) NOT NULL,
  `password_hash` varchar(200) NOT NULL,
  `platform_admin` tinyint(1) NOT NULL DEFAULT '0',
  `active` tinyint(1) NOT NULL DEFAULT '1',
  `auth_version` bigint NOT NULL DEFAULT '1',
  PRIMARY KEY (`id`),
  UNIQUE KEY `login_key` (`login_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `account_vip`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `account_vip` (
  `account_id` varchar(36) NOT NULL,
  `starts_at` datetime(6) NOT NULL,
  `expires_at` datetime(6) NOT NULL,
  `revoked_at` datetime(6) DEFAULT NULL,
  `revision` bigint NOT NULL DEFAULT '1',
  `updated_by` varchar(36) NOT NULL,
  PRIMARY KEY (`account_id`),
  KEY `updated_by` (`updated_by`),
  CONSTRAINT `account_vip_ibfk_1` FOREIGN KEY (`account_id`) REFERENCES `account` (`id`),
  CONSTRAINT `account_vip_ibfk_2` FOREIGN KEY (`updated_by`) REFERENCES `account` (`id`),
  CONSTRAINT `account_vip_chk_1` CHECK ((`starts_at` < `expires_at`))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `audit_event`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `audit_event` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `actor_account_id` varchar(36) NOT NULL,
  `action` varchar(80) NOT NULL,
  `target_id` varchar(36) NOT NULL,
  `detail` varchar(4000) NOT NULL,
  `occurred_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `request_id` varchar(36) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `actor_account_id` (`actor_account_id`),
  KEY `audit_target` (`org_id`,`target_id`,`occurred_at`),
  KEY `audit_event_time` (`occurred_at`,`id`),
  CONSTRAINT `audit_event_ibfk_1` FOREIGN KEY (`org_id`) REFERENCES `organization` (`id`),
  CONSTRAINT `audit_event_ibfk_2` FOREIGN KEY (`actor_account_id`) REFERENCES `account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `auth_invalidation`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `auth_invalidation` (
  `id` varchar(36) NOT NULL,
  `account_id` varchar(36) NOT NULL,
  `queued_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `account_id` (`account_id`),
  KEY `auth_invalidation_pending` (`queued_at`,`id`),
  CONSTRAINT `auth_invalidation_ibfk_1` FOREIGN KEY (`account_id`) REFERENCES `account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `classroom_quiz`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `classroom_quiz` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `context_id` varchar(36) NOT NULL,
  `owner_member_id` varchar(36) NOT NULL,
  `snapshot_id` varchar(36) NOT NULL,
  `title` varchar(200) NOT NULL,
  `opens_at` timestamp NOT NULL,
  `closes_at` timestamp NOT NULL,
  `duration_minutes` int NOT NULL,
  `question_count` int NOT NULL,
  `max_attempts` int NOT NULL,
  `redraw` tinyint(1) NOT NULL,
  `selection_strategy` varchar(40) NOT NULL DEFAULT 'UNIFORM_RANDOM',
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  KEY `org_id_2` (`org_id`,`context_id`),
  KEY `classroom_quiz_owner` (`org_id`,`owner_member_id`,`id`),
  KEY `classroom_quiz_snapshot` (`org_id`,`snapshot_id`),
  CONSTRAINT `classroom_quiz_ibfk_1` FOREIGN KEY (`org_id`, `context_id`) REFERENCES `org_node` (`org_id`, `id`),
  CONSTRAINT `classroom_quiz_ibfk_2` FOREIGN KEY (`org_id`, `owner_member_id`) REFERENCES `org_member` (`org_id`, `id`),
  CONSTRAINT `classroom_quiz_ibfk_3` FOREIGN KEY (`org_id`, `snapshot_id`) REFERENCES `paper_snapshot` (`org_id`, `id`),
  CONSTRAINT `classroom_quiz_chk_1` CHECK ((`opens_at` < `closes_at`)),
  CONSTRAINT `classroom_quiz_chk_2` CHECK ((`duration_minutes` between 1 and 1440)),
  CONSTRAINT `classroom_quiz_chk_3` CHECK ((`question_count` between 1 and 50)),
  CONSTRAINT `classroom_quiz_chk_4` CHECK ((`max_attempts` between 1 and 10))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `classroom_quiz_assignment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `classroom_quiz_assignment` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `quiz_id` varchar(36) NOT NULL,
  `member_id` varchar(36) NOT NULL,
  `member_name` varchar(200) NOT NULL,
  `closes_at` timestamp NOT NULL,
  `revision` bigint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`quiz_id`,`member_id`),
  UNIQUE KEY `org_id_2` (`org_id`,`quiz_id`,`id`),
  KEY `classroom_quiz_member` (`org_id`,`member_id`,`quiz_id`),
  CONSTRAINT `classroom_quiz_assignment_ibfk_1` FOREIGN KEY (`org_id`, `quiz_id`) REFERENCES `classroom_quiz` (`org_id`, `id`),
  CONSTRAINT `classroom_quiz_assignment_ibfk_2` FOREIGN KEY (`org_id`, `member_id`) REFERENCES `org_member` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `classroom_quiz_attempt`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `classroom_quiz_attempt` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `quiz_id` varchar(36) NOT NULL,
  `assignment_id` varchar(36) NOT NULL,
  `attempt_no` int NOT NULL,
  `started_at` timestamp NOT NULL,
  `deadline_at` timestamp NOT NULL,
  `submitted_at` timestamp NULL DEFAULT NULL,
  `state` varchar(20) NOT NULL,
  `revision` bigint NOT NULL DEFAULT '0',
  `submitted_from_revision` bigint DEFAULT NULL,
  `submission_hash` varchar(64) DEFAULT NULL,
  `positions_json` longtext NOT NULL,
  `answers_json` longtext NOT NULL,
  `score` decimal(12,2) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`assignment_id`,`attempt_no`),
  KEY `org_id_2` (`org_id`,`quiz_id`,`assignment_id`),
  KEY `classroom_quiz_attempt_due` (`state`,`deadline_at`),
  CONSTRAINT `classroom_quiz_attempt_ibfk_1` FOREIGN KEY (`org_id`, `quiz_id`, `assignment_id`) REFERENCES `classroom_quiz_assignment` (`org_id`, `quiz_id`, `id`),
  CONSTRAINT `classroom_quiz_attempt_chk_1` CHECK ((`started_at` < `deadline_at`)),
  CONSTRAINT `classroom_quiz_attempt_chk_2` CHECK ((`state` in (_utf8mb4'IN_PROGRESS',_utf8mb4'SUBMITTED',_utf8mb4'AUTO_SUBMITTED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `classroom_quiz_request`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `classroom_quiz_request` (
  `org_id` varchar(36) NOT NULL,
  `actor_account_id` varchar(36) NOT NULL,
  `request_key` varchar(100) NOT NULL,
  `request_hash` varchar(64) NOT NULL,
  `quiz_id` varchar(36) NOT NULL,
  PRIMARY KEY (`org_id`,`actor_account_id`,`request_key`),
  KEY `org_id` (`org_id`,`quiz_id`),
  KEY `actor_account_id` (`actor_account_id`),
  CONSTRAINT `classroom_quiz_request_ibfk_1` FOREIGN KEY (`org_id`, `quiz_id`) REFERENCES `classroom_quiz` (`org_id`, `id`),
  CONSTRAINT `classroom_quiz_request_ibfk_2` FOREIGN KEY (`actor_account_id`) REFERENCES `account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `draft_attachment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `draft_attachment` (
  `org_id` varchar(36) NOT NULL,
  `draft_id` varchar(36) NOT NULL,
  `attachment_id` varchar(36) NOT NULL,
  `purpose` varchar(10) NOT NULL,
  PRIMARY KEY (`org_id`,`draft_id`,`attachment_id`,`purpose`),
  KEY `org_id` (`org_id`,`attachment_id`),
  CONSTRAINT `draft_attachment_ibfk_1` FOREIGN KEY (`org_id`, `draft_id`) REFERENCES `question_draft` (`org_id`, `id`),
  CONSTRAINT `draft_attachment_ibfk_2` FOREIGN KEY (`org_id`, `attachment_id`) REFERENCES `question_attachment` (`org_id`, `id`),
  CONSTRAINT `draft_attachment_chk_1` CHECK ((`purpose` in (_utf8mb4'BODY',_utf8mb4'ANSWER')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `exam_activity`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exam_activity` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `context_id` varchar(36) NOT NULL,
  `owner_member_id` varchar(36) NOT NULL,
  `title` varchar(200) NOT NULL,
  `state` varchar(16) NOT NULL DEFAULT 'DRAFT',
  `snapshot_id` varchar(36) NOT NULL,
  `start_at` timestamp NOT NULL,
  `end_at` timestamp NOT NULL,
  `duration_minutes` int NOT NULL,
  `selectors_json` longtext NOT NULL,
  `revision` bigint NOT NULL DEFAULT '0',
  `roster_digest` varchar(64) DEFAULT NULL,
  `cancellation_reason` varchar(2000) DEFAULT NULL,
  `published_at` timestamp NULL DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `invalidation_reason` varchar(2000) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  KEY `org_id_2` (`org_id`,`context_id`),
  KEY `org_id_4` (`org_id`,`snapshot_id`),
  KEY `exam_owner_list` (`org_id`,`owner_member_id`,`id`),
  CONSTRAINT `exam_activity_ibfk_1` FOREIGN KEY (`org_id`) REFERENCES `organization` (`id`),
  CONSTRAINT `exam_activity_ibfk_2` FOREIGN KEY (`org_id`, `context_id`) REFERENCES `org_node` (`org_id`, `id`),
  CONSTRAINT `exam_activity_ibfk_3` FOREIGN KEY (`org_id`, `owner_member_id`) REFERENCES `org_member` (`org_id`, `id`),
  CONSTRAINT `exam_activity_ibfk_4` FOREIGN KEY (`org_id`, `snapshot_id`) REFERENCES `paper_snapshot` (`org_id`, `id`),
  CONSTRAINT `exam_activity_chk_1` CHECK ((`state` in (_utf8mb4'DRAFT',_utf8mb4'PUBLISHED',_utf8mb4'CANCELLED',_utf8mb4'DISCARDED'))),
  CONSTRAINT `exam_activity_chk_2` CHECK (((`duration_minutes` > 0) and (`duration_minutes` <= 10080))),
  CONSTRAINT `exam_activity_chk_3` CHECK ((`start_at` < `end_at`)),
  CONSTRAINT `exam_invalidation_requires_publication` CHECK (((`invalidation_reason` is null) or (`state` = _utf8mb4'PUBLISHED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `exam_archive`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exam_archive` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `exam_id` varchar(36) NOT NULL,
  `space_id` varchar(36) NOT NULL,
  `exam_revision` bigint NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`exam_id`),
  KEY `archive_space_list` (`org_id`,`space_id`,`id`),
  CONSTRAINT `exam_archive_ibfk_1` FOREIGN KEY (`org_id`, `exam_id`) REFERENCES `exam_activity` (`org_id`, `id`),
  CONSTRAINT `exam_archive_ibfk_2` FOREIGN KEY (`org_id`, `space_id`) REFERENCES `space` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `exam_attempt`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exam_attempt` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `exam_id` varchar(36) NOT NULL,
  `candidate_id` varchar(36) NOT NULL,
  `snapshot_id` varchar(36) NOT NULL,
  `started_at` timestamp NOT NULL,
  `deadline_at` timestamp NOT NULL,
  `submitted_at` timestamp NULL DEFAULT NULL,
  `state` varchar(20) NOT NULL DEFAULT 'IN_PROGRESS',
  `answers_json` longtext NOT NULL,
  `revision` bigint NOT NULL DEFAULT '0',
  `submitted_from_revision` bigint DEFAULT NULL,
  `submission_hash` varchar(64) DEFAULT NULL,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  UNIQUE KEY `org_id_2` (`org_id`,`candidate_id`),
  KEY `org_id_3` (`org_id`,`exam_id`,`candidate_id`,`snapshot_id`),
  KEY `attempt_deadlines` (`state`,`deadline_at`,`org_id`,`exam_id`),
  CONSTRAINT `exam_attempt_ibfk_1` FOREIGN KEY (`org_id`, `id`) REFERENCES `resource` (`org_id`, `id`),
  CONSTRAINT `exam_attempt_ibfk_2` FOREIGN KEY (`org_id`, `exam_id`, `candidate_id`, `snapshot_id`) REFERENCES `exam_candidate` (`org_id`, `exam_id`, `id`, `snapshot_id`),
  CONSTRAINT `exam_attempt_chk_1` CHECK ((`state` in (_utf8mb4'IN_PROGRESS',_utf8mb4'SUBMITTED',_utf8mb4'AUTO_SUBMITTED',_utf8mb4'CANCELLED'))),
  CONSTRAINT `exam_attempt_chk_2` CHECK ((`started_at` < `deadline_at`))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `exam_candidate`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exam_candidate` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `exam_id` varchar(36) NOT NULL,
  `member_id` varchar(36) NOT NULL,
  `member_name` varchar(200) NOT NULL,
  `snapshot_id` varchar(36) NOT NULL,
  `participation` varchar(20) NOT NULL DEFAULT 'NOT_STARTED',
  `sources_json` longtext NOT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  UNIQUE KEY `org_id_2` (`org_id`,`exam_id`,`member_id`),
  UNIQUE KEY `candidate_attempt_scope` (`org_id`,`exam_id`,`id`,`snapshot_id`),
  KEY `org_id_3` (`org_id`,`exam_id`,`snapshot_id`),
  KEY `candidate_person_exam` (`org_id`,`member_id`,`exam_id`),
  CONSTRAINT `exam_candidate_ibfk_1` FOREIGN KEY (`org_id`, `exam_id`, `snapshot_id`) REFERENCES `exam_snapshot_binding` (`org_id`, `exam_id`, `snapshot_id`),
  CONSTRAINT `exam_candidate_ibfk_2` FOREIGN KEY (`org_id`, `member_id`) REFERENCES `org_member` (`org_id`, `id`),
  CONSTRAINT `exam_candidate_chk_1` CHECK ((`participation` in (_utf8mb4'NOT_STARTED',_utf8mb4'IN_PROGRESS',_utf8mb4'SUBMITTED',_utf8mb4'ABSENT')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `exam_organizer_history`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exam_organizer_history` (
  `org_id` varchar(36) NOT NULL,
  `exam_id` varchar(36) NOT NULL,
  `member_id` varchar(36) NOT NULL,
  PRIMARY KEY (`org_id`,`exam_id`,`member_id`),
  KEY `org_id` (`org_id`,`member_id`),
  CONSTRAINT `exam_organizer_history_ibfk_1` FOREIGN KEY (`org_id`, `exam_id`) REFERENCES `exam_activity` (`org_id`, `id`),
  CONSTRAINT `exam_organizer_history_ibfk_2` FOREIGN KEY (`org_id`, `member_id`) REFERENCES `org_member` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `exam_request`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exam_request` (
  `org_id` varchar(36) NOT NULL,
  `actor_account_id` varchar(36) NOT NULL,
  `request_key` varchar(100) NOT NULL,
  `request_hash` varchar(64) NOT NULL,
  `exam_id` varchar(36) NOT NULL,
  PRIMARY KEY (`org_id`,`actor_account_id`,`request_key`),
  KEY `org_id` (`org_id`,`exam_id`),
  KEY `actor_account_id` (`actor_account_id`),
  CONSTRAINT `exam_request_ibfk_1` FOREIGN KEY (`org_id`, `exam_id`) REFERENCES `exam_activity` (`org_id`, `id`),
  CONSTRAINT `exam_request_ibfk_2` FOREIGN KEY (`actor_account_id`) REFERENCES `account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `exam_result`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exam_result` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `exam_id` varchar(36) NOT NULL,
  `candidate_id` varchar(36) NOT NULL,
  `owner_member_id` varchar(36) NOT NULL,
  `attempt_id` varchar(36) DEFAULT NULL,
  `snapshot_id` varchar(36) NOT NULL,
  `exam_title` varchar(200) NOT NULL,
  `outcome` varchar(16) NOT NULL,
  `grading_state` varchar(16) NOT NULL,
  `max_score` decimal(12,2) NOT NULL,
  `partial_score` decimal(12,2) NOT NULL,
  `total_score` decimal(12,2) DEFAULT NULL,
  `items_json` longtext NOT NULL,
  `revision` bigint NOT NULL DEFAULT '0',
  `assignment_revision` bigint NOT NULL DEFAULT '0',
  `active_task_id` varchar(36) DEFAULT NULL,
  `corrected` tinyint(1) NOT NULL DEFAULT '0',
  `finalized_at` timestamp NULL DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `scored_attempt_revision` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  UNIQUE KEY `org_id_2` (`org_id`,`candidate_id`),
  UNIQUE KEY `org_id_3` (`org_id`,`exam_id`,`id`),
  KEY `org_id_4` (`org_id`,`exam_id`,`candidate_id`,`snapshot_id`),
  KEY `org_id_5` (`org_id`,`owner_member_id`),
  KEY `org_id_6` (`org_id`,`attempt_id`),
  KEY `active_grading_task` (`org_id`,`id`,`active_task_id`),
  KEY `result_exam_list` (`org_id`,`exam_id`,`id`),
  CONSTRAINT `active_grading_task` FOREIGN KEY (`org_id`, `id`, `active_task_id`) REFERENCES `grading_task` (`org_id`, `result_id`, `id`),
  CONSTRAINT `exam_result_ibfk_1` FOREIGN KEY (`org_id`, `exam_id`, `candidate_id`, `snapshot_id`) REFERENCES `exam_candidate` (`org_id`, `exam_id`, `id`, `snapshot_id`),
  CONSTRAINT `exam_result_ibfk_2` FOREIGN KEY (`org_id`, `owner_member_id`) REFERENCES `org_member` (`org_id`, `id`),
  CONSTRAINT `exam_result_ibfk_3` FOREIGN KEY (`org_id`, `attempt_id`) REFERENCES `exam_attempt` (`org_id`, `id`),
  CONSTRAINT `exam_result_chk_1` CHECK ((`outcome` in (_utf8mb4'NORMAL',_utf8mb4'ABSENT',_utf8mb4'CANCELLED'))),
  CONSTRAINT `exam_result_chk_2` CHECK ((`grading_state` in (_utf8mb4'PENDING',_utf8mb4'PARTIAL',_utf8mb4'FINAL')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `exam_result_policy`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exam_result_policy` (
  `org_id` varchar(36) NOT NULL,
  `exam_id` varchar(36) NOT NULL,
  `mode` varchar(16) NOT NULL DEFAULT 'HIDDEN',
  `revision` bigint NOT NULL DEFAULT '0',
  PRIMARY KEY (`org_id`,`exam_id`),
  CONSTRAINT `exam_result_policy_ibfk_1` FOREIGN KEY (`org_id`, `exam_id`) REFERENCES `exam_activity` (`org_id`, `id`),
  CONSTRAINT `exam_result_policy_chk_1` CHECK ((`mode` in (_utf8mb4'HIDDEN',_utf8mb4'SCORE',_utf8mb4'DETAILS')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `exam_roster_ref`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exam_roster_ref` (
  `archive_id` varchar(36) NOT NULL,
  PRIMARY KEY (`archive_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `exam_snapshot_binding`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exam_snapshot_binding` (
  `org_id` varchar(36) NOT NULL,
  `exam_id` varchar(36) NOT NULL,
  `snapshot_id` varchar(36) NOT NULL,
  PRIMARY KEY (`org_id`,`exam_id`),
  UNIQUE KEY `org_id` (`org_id`,`exam_id`,`snapshot_id`),
  KEY `snapshot_exam_holds` (`org_id`,`snapshot_id`),
  CONSTRAINT `exam_snapshot_binding_ibfk_1` FOREIGN KEY (`org_id`, `exam_id`) REFERENCES `exam_activity` (`org_id`, `id`),
  CONSTRAINT `exam_snapshot_binding_ibfk_2` FOREIGN KEY (`org_id`, `snapshot_id`) REFERENCES `paper_snapshot` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `exam_submission_job`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exam_submission_job` (
  `org_id` varchar(36) NOT NULL,
  `attempt_id` varchar(36) NOT NULL,
  `available_at` timestamp NOT NULL,
  `failures` int NOT NULL DEFAULT '0',
  `attempt_revision` bigint NOT NULL DEFAULT '0',
  `recovery_revision` bigint NOT NULL DEFAULT '0',
  `failed_at` timestamp NULL DEFAULT NULL,
  `last_error` varchar(120) DEFAULT NULL,
  `request_id` varchar(36) DEFAULT NULL,
  `recovery_request_id` varchar(36) DEFAULT NULL,
  PRIMARY KEY (`org_id`,`attempt_id`),
  KEY `exam_submission_due` (`available_at`,`org_id`,`attempt_id`),
  KEY `exam_submission_ready` (`failed_at`,`available_at`,`org_id`,`attempt_id`),
  CONSTRAINT `exam_submission_job_ibfk_1` FOREIGN KEY (`org_id`, `attempt_id`) REFERENCES `exam_attempt` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `grading_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `grading_record` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `exam_id` varchar(36) NOT NULL,
  `result_id` varchar(36) NOT NULL,
  `task_id` varchar(36) NOT NULL,
  `grader_member_id` varchar(36) NOT NULL,
  `submitted_result_revision` bigint NOT NULL,
  `kind` varchar(16) NOT NULL,
  `completed_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  UNIQUE KEY `org_id_2` (`org_id`,`task_id`),
  KEY `org_id_3` (`org_id`,`result_id`,`task_id`),
  KEY `grading_records_result` (`org_id`,`result_id`,`id`),
  CONSTRAINT `grading_record_ibfk_1` FOREIGN KEY (`org_id`, `result_id`, `task_id`) REFERENCES `grading_task` (`org_id`, `result_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `grading_task`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `grading_task` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `exam_id` varchar(36) NOT NULL,
  `result_id` varchar(36) NOT NULL,
  `grader_member_id` varchar(36) NOT NULL,
  `kind` varchar(16) NOT NULL,
  `state` varchar(16) NOT NULL,
  `assignment_revision` bigint NOT NULL,
  `opened_result_revision` bigint NOT NULL,
  `reason` varchar(2000) NOT NULL,
  `completion_hash` varchar(64) DEFAULT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `completed_at` timestamp NULL DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  UNIQUE KEY `org_id_2` (`org_id`,`result_id`,`id`),
  UNIQUE KEY `org_id_3` (`org_id`,`result_id`,`assignment_revision`),
  KEY `org_id_4` (`org_id`,`exam_id`,`result_id`),
  KEY `grader_tasks` (`org_id`,`grader_member_id`,`id`),
  CONSTRAINT `grading_task_ibfk_1` FOREIGN KEY (`org_id`, `exam_id`, `result_id`) REFERENCES `exam_result` (`org_id`, `exam_id`, `id`),
  CONSTRAINT `grading_task_ibfk_2` FOREIGN KEY (`org_id`, `grader_member_id`) REFERENCES `org_member` (`org_id`, `id`),
  CONSTRAINT `grading_task_chk_1` CHECK ((`kind` in (_utf8mb4'GRADE',_utf8mb4'CORRECTION'))),
  CONSTRAINT `grading_task_chk_2` CHECK ((`state` in (_utf8mb4'ACTIVE',_utf8mb4'REPLACED',_utf8mb4'COMPLETED',_utf8mb4'CANCELLED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `learning_creation`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `learning_creation` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `owner_id` varchar(36) NOT NULL,
  `started_at` timestamp NOT NULL,
  PRIMARY KEY (`id`),
  KEY `learning_creation_rate` (`org_id`,`owner_id`,`started_at`),
  CONSTRAINT `learning_creation_ibfk_1` FOREIGN KEY (`org_id`, `owner_id`) REFERENCES `org_member` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `learning_policy`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `learning_policy` (
  `org_id` varchar(36) NOT NULL,
  `session_seconds` int NOT NULL,
  `score_seconds` int NOT NULL,
  PRIMARY KEY (`org_id`),
  CONSTRAINT `learning_policy_ibfk_1` FOREIGN KEY (`org_id`) REFERENCES `organization` (`id`),
  CONSTRAINT `learning_policy_chk_1` CHECK (((`session_seconds` > 0) and (`score_seconds` >= `session_seconds`)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `learning_run`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `learning_run` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `owner_id` varchar(36) NOT NULL,
  `started_at` timestamp NOT NULL,
  `session_end` timestamp NOT NULL,
  `score_end` timestamp NOT NULL,
  `sources_json` longtext NOT NULL,
  `submitted_revision` bigint DEFAULT NULL,
  `revision` bigint NOT NULL DEFAULT '0',
  `mode` varchar(16) NOT NULL DEFAULT 'SELF_TEST',
  `finished_at` timestamp NULL DEFAULT NULL,
  `test_id` varchar(36) DEFAULT NULL,
  `answer_deadline` timestamp NULL DEFAULT NULL,
  `frozen_items_json` longtext,
  `saved_answers_json` longtext,
  `feedback_at` timestamp NULL DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `learning_owner` (`org_id`,`owner_id`,`id`),
  KEY `learning_run_test` (`test_id`),
  KEY `learning_run_due` (`answer_deadline`,`submitted_revision`,`id`),
  CONSTRAINT `learning_run_ibfk_1` FOREIGN KEY (`org_id`, `owner_id`) REFERENCES `org_member` (`org_id`, `id`),
  CONSTRAINT `learning_run_test` FOREIGN KEY (`test_id`) REFERENCES `learning_test` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `learning_score`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `learning_score` (
  `run_id` varchar(36) NOT NULL,
  `expires_at` timestamp NOT NULL,
  `items_json` longtext NOT NULL,
  PRIMARY KEY (`run_id`),
  KEY `learning_score_expiry` (`expires_at`),
  CONSTRAINT `learning_score_ibfk_1` FOREIGN KEY (`run_id`) REFERENCES `learning_run` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `learning_test`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `learning_test` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `owner_id` varchar(36) NOT NULL,
  `account_id` varchar(36) NOT NULL,
  `title` varchar(200) NOT NULL,
  `settings_json` text NOT NULL,
  `selection_json` longtext NOT NULL,
  `first_picks_json` longtext,
  `attempts_started` int NOT NULL DEFAULT '0',
  `latest_run_id` varchar(36) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `learning_test_owner` (`org_id`,`owner_id`),
  KEY `learning_test_account` (`account_id`),
  KEY `learning_test_directory` (`org_id`,`account_id`,`owner_id`,`id`),
  CONSTRAINT `learning_test_account` FOREIGN KEY (`account_id`) REFERENCES `account` (`id`),
  CONSTRAINT `learning_test_owner` FOREIGN KEY (`org_id`, `owner_id`) REFERENCES `org_member` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `membership_category`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `membership_category` (
  `org_id` varchar(36) NOT NULL,
  `node_id` varchar(36) NOT NULL,
  `member_id` varchar(36) NOT NULL,
  `category` varchar(10) NOT NULL,
  `active` tinyint(1) NOT NULL,
  PRIMARY KEY (`org_id`,`node_id`,`member_id`,`category`),
  KEY `org_id` (`org_id`,`member_id`),
  CONSTRAINT `membership_category_ibfk_1` FOREIGN KEY (`org_id`, `node_id`) REFERENCES `org_node` (`org_id`, `id`),
  CONSTRAINT `membership_category_ibfk_2` FOREIGN KEY (`org_id`, `member_id`) REFERENCES `org_member` (`org_id`, `id`),
  CONSTRAINT `membership_category_chk_1` CHECK ((`category` in (_utf8mb4'STUDENT',_utf8mb4'STAFF',_utf8mb4'OTHER')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `node_membership`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `node_membership` (
  `org_id` varchar(36) NOT NULL,
  `node_id` varchar(36) NOT NULL,
  `member_id` varchar(36) NOT NULL,
  PRIMARY KEY (`org_id`,`node_id`,`member_id`),
  KEY `membership_member` (`org_id`,`member_id`,`node_id`),
  CONSTRAINT `node_membership_ibfk_1` FOREIGN KEY (`org_id`, `node_id`) REFERENCES `org_node` (`org_id`, `id`),
  CONSTRAINT `node_membership_ibfk_2` FOREIGN KEY (`org_id`, `member_id`) REFERENCES `org_member` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `org_command_receipt`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `org_command_receipt` (
  `org_id` varchar(36) NOT NULL,
  `actor_id` varchar(36) NOT NULL,
  `operation` varchar(32) NOT NULL,
  `request_key` varchar(100) NOT NULL,
  `request_hash` varchar(64) NOT NULL,
  `response_json` varchar(4000) NOT NULL,
  `expires_at` timestamp NOT NULL,
  PRIMARY KEY (`org_id`,`actor_id`,`operation`,`request_key`),
  KEY `actor_id` (`actor_id`),
  KEY `org_receipt_expiry` (`expires_at`),
  CONSTRAINT `org_command_receipt_ibfk_1` FOREIGN KEY (`org_id`) REFERENCES `organization` (`id`),
  CONSTRAINT `org_command_receipt_ibfk_2` FOREIGN KEY (`actor_id`) REFERENCES `account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `org_member`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `org_member` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `account_id` varchar(36) DEFAULT NULL,
  `name` varchar(200) NOT NULL,
  `active` tinyint(1) NOT NULL DEFAULT '1',
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  UNIQUE KEY `org_id_2` (`org_id`,`account_id`),
  KEY `member_account` (`account_id`,`active`),
  CONSTRAINT `org_member_ibfk_1` FOREIGN KEY (`org_id`) REFERENCES `organization` (`id`),
  CONSTRAINT `org_member_ibfk_2` FOREIGN KEY (`account_id`) REFERENCES `account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `org_node`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `org_node` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `parent_id` varchar(36) DEFAULT NULL,
  `name` varchar(200) NOT NULL,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  KEY `node_parent` (`org_id`,`parent_id`),
  CONSTRAINT `org_node_ibfk_1` FOREIGN KEY (`org_id`) REFERENCES `organization` (`id`),
  CONSTRAINT `org_node_ibfk_2` FOREIGN KEY (`org_id`, `parent_id`) REFERENCES `org_node` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `org_role`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `org_role` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `node_id` varchar(36) NOT NULL,
  `parent_role_id` varchar(36) DEFAULT NULL,
  `name` varchar(200) NOT NULL,
  `enabled` tinyint(1) NOT NULL,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  KEY `org_id_2` (`org_id`,`node_id`),
  KEY `org_id_3` (`org_id`,`parent_role_id`),
  CONSTRAINT `org_role_ibfk_1` FOREIGN KEY (`org_id`, `node_id`) REFERENCES `org_node` (`org_id`, `id`),
  CONSTRAINT `org_role_ibfk_2` FOREIGN KEY (`org_id`, `parent_role_id`) REFERENCES `org_role` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `organization`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `organization` (
  `id` varchar(36) NOT NULL,
  `name` varchar(200) NOT NULL,
  `root_node_id` varchar(36) NOT NULL,
  `policy_revision` bigint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `paper`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `paper` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `owner_member_id` varchar(36) NOT NULL,
  `title` varchar(200) NOT NULL,
  `state` varchar(16) NOT NULL DEFAULT 'DRAFT',
  `revision` bigint NOT NULL DEFAULT '0',
  `structure_json` longtext NOT NULL,
  `selections_json` longtext NOT NULL,
  `generation_json` longtext,
  `max_score` decimal(12,2) NOT NULL DEFAULT '0.00',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `latest_snapshot_id` varchar(36) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  KEY `paper_owner` (`org_id`,`owner_member_id`,`state`,`id`),
  KEY `paper_latest_snapshot` (`org_id`,`latest_snapshot_id`),
  CONSTRAINT `paper_ibfk_1` FOREIGN KEY (`org_id`, `id`) REFERENCES `resource` (`org_id`, `id`),
  CONSTRAINT `paper_ibfk_2` FOREIGN KEY (`org_id`, `owner_member_id`) REFERENCES `org_member` (`org_id`, `id`),
  CONSTRAINT `paper_latest_snapshot` FOREIGN KEY (`org_id`, `latest_snapshot_id`) REFERENCES `paper_snapshot` (`org_id`, `id`),
  CONSTRAINT `paper_chk_1` CHECK ((`state` in (_utf8mb4'DRAFT',_utf8mb4'COMPLETED',_utf8mb4'DISCARDED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `paper_request`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `paper_request` (
  `org_id` varchar(36) NOT NULL,
  `actor_account_id` varchar(36) NOT NULL,
  `request_key` varchar(100) NOT NULL,
  `request_hash` varchar(64) NOT NULL,
  `paper_id` varchar(36) NOT NULL,
  PRIMARY KEY (`org_id`,`actor_account_id`,`request_key`),
  KEY `org_id` (`org_id`,`paper_id`),
  KEY `actor_account_id` (`actor_account_id`),
  CONSTRAINT `paper_request_ibfk_1` FOREIGN KEY (`org_id`, `paper_id`) REFERENCES `paper` (`org_id`, `id`),
  CONSTRAINT `paper_request_ibfk_2` FOREIGN KEY (`actor_account_id`) REFERENCES `account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `paper_snapshot`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `paper_snapshot` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `paper_id` varchar(36) NOT NULL,
  `snapshot_no` int NOT NULL,
  `from_revision` bigint NOT NULL,
  `schema_version` int NOT NULL DEFAULT '1',
  `title` varchar(200) NOT NULL,
  `max_score` decimal(12,2) NOT NULL,
  `body_json` longtext NOT NULL,
  `answers_json` longtext NOT NULL,
  `content_hash` varchar(64) NOT NULL,
  `submission_hash` varchar(64) NOT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  UNIQUE KEY `org_id_2` (`org_id`,`paper_id`,`snapshot_no`),
  UNIQUE KEY `org_id_3` (`org_id`,`paper_id`,`from_revision`),
  CONSTRAINT `paper_snapshot_ibfk_1` FOREIGN KEY (`org_id`, `id`) REFERENCES `resource` (`org_id`, `id`),
  CONSTRAINT `paper_snapshot_ibfk_2` FOREIGN KEY (`org_id`, `paper_id`) REFERENCES `paper` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `platform_audit_event`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `platform_audit_event` (
  `id` varchar(36) NOT NULL,
  `actor_account_id` varchar(36) NOT NULL,
  `action` varchar(80) NOT NULL,
  `target_id` varchar(36) NOT NULL,
  `request_id` varchar(36) DEFAULT NULL,
  `occurred_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `platform_audit_actor` (`actor_account_id`),
  KEY `platform_audit_time` (`occurred_at`,`id`),
  CONSTRAINT `platform_audit_actor` FOREIGN KEY (`actor_account_id`) REFERENCES `account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `platform_resource`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `platform_resource` (
  `id` varchar(36) NOT NULL,
  `title` varchar(200) NOT NULL,
  `description` varchar(4000) NOT NULL,
  `published` tinyint(1) NOT NULL DEFAULT '0',
  `file_name` varchar(200) DEFAULT NULL,
  `file_data` longblob,
  `created_by` varchar(36) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `created_by` (`created_by`),
  KEY `platform_resource_public_page` (`published`,`id`),
  CONSTRAINT `platform_resource_ibfk_1` FOREIGN KEY (`created_by`) REFERENCES `account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `previous_member_binding`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `previous_member_binding` (
  `org_id` varchar(36) NOT NULL,
  `member_id` varchar(36) NOT NULL,
  `account_id` varchar(36) NOT NULL,
  PRIMARY KEY (`org_id`,`member_id`),
  KEY `account_id` (`account_id`),
  CONSTRAINT `previous_member_binding_ibfk_1` FOREIGN KEY (`org_id`, `member_id`) REFERENCES `org_member` (`org_id`, `id`),
  CONSTRAINT `previous_member_binding_ibfk_2` FOREIGN KEY (`account_id`) REFERENCES `account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `question`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `question` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `state` varchar(16) NOT NULL,
  `revision` bigint NOT NULL DEFAULT '0',
  `latest_version_id` varchar(36) DEFAULT NULL,
  `active_draft_id` varchar(36) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  KEY `question_latest` (`org_id`,`latest_version_id`),
  KEY `question_active_draft` (`org_id`,`active_draft_id`),
  CONSTRAINT `question_active_draft` FOREIGN KEY (`org_id`, `active_draft_id`) REFERENCES `question_draft` (`org_id`, `id`),
  CONSTRAINT `question_ibfk_1` FOREIGN KEY (`org_id`, `id`) REFERENCES `resource` (`org_id`, `id`),
  CONSTRAINT `question_latest` FOREIGN KEY (`org_id`, `latest_version_id`) REFERENCES `question_version` (`org_id`, `id`),
  CONSTRAINT `question_chk_1` CHECK ((`state` in (_utf8mb4'DRAFT',_utf8mb4'ACTIVE',_utf8mb4'RETIRED',_utf8mb4'DISCARDED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `question_attachment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `question_attachment` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `uploaded_by` varchar(36) NOT NULL,
  `file_name` varchar(200) NOT NULL,
  `mime_type` varchar(100) NOT NULL,
  `byte_size` bigint NOT NULL,
  `sha256` varchar(64) NOT NULL,
  `file_data` longblob,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  KEY `org_id_2` (`org_id`,`uploaded_by`),
  CONSTRAINT `question_attachment_ibfk_1` FOREIGN KEY (`org_id`, `uploaded_by`) REFERENCES `org_member` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `question_draft`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `question_draft` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `question_id` varchar(36) NOT NULL,
  `editor_member_id` varchar(36) NOT NULL,
  `target_space_id` varchar(36) NOT NULL,
  `target_directory_id` varchar(36) DEFAULT NULL,
  `source_ref_id` varchar(36) DEFAULT NULL,
  `base_version_id` varchar(36) DEFAULT NULL,
  `base_question_revision` bigint NOT NULL,
  `revision` bigint NOT NULL DEFAULT '0',
  `state` varchar(16) NOT NULL,
  `content_json` longtext,
  `completed_version_id` varchar(36) DEFAULT NULL,
  `completion_revision` bigint DEFAULT NULL,
  `completed_ref_id` varchar(36) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  KEY `org_id_2` (`org_id`,`question_id`),
  KEY `org_id_4` (`org_id`,`target_space_id`),
  KEY `draft_editor` (`org_id`,`editor_member_id`,`state`,`id`),
  CONSTRAINT `question_draft_ibfk_1` FOREIGN KEY (`org_id`, `question_id`) REFERENCES `question` (`org_id`, `id`),
  CONSTRAINT `question_draft_ibfk_2` FOREIGN KEY (`org_id`, `editor_member_id`) REFERENCES `org_member` (`org_id`, `id`),
  CONSTRAINT `question_draft_ibfk_3` FOREIGN KEY (`org_id`, `target_space_id`) REFERENCES `space` (`org_id`, `id`),
  CONSTRAINT `question_draft_chk_1` CHECK ((`state` in (_utf8mb4'ACTIVE',_utf8mb4'COMPLETED',_utf8mb4'DISCARDED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `question_request`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `question_request` (
  `org_id` varchar(36) NOT NULL,
  `actor_account_id` varchar(36) NOT NULL,
  `operation` varchar(20) NOT NULL,
  `request_key` varchar(100) NOT NULL,
  `request_hash` varchar(64) NOT NULL,
  `target_id` varchar(36) NOT NULL,
  PRIMARY KEY (`org_id`,`actor_account_id`,`operation`,`request_key`),
  KEY `actor_account_id` (`actor_account_id`),
  CONSTRAINT `question_request_ibfk_1` FOREIGN KEY (`org_id`) REFERENCES `organization` (`id`),
  CONSTRAINT `question_request_ibfk_2` FOREIGN KEY (`actor_account_id`) REFERENCES `account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `question_version`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `question_version` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `question_id` varchar(36) NOT NULL,
  `version_no` int NOT NULL,
  `type` varchar(20) NOT NULL,
  `title` varchar(200) NOT NULL,
  `tags_json` varchar(4096) NOT NULL,
  `difficulty` varchar(16) DEFAULT NULL,
  `body_json` longtext NOT NULL,
  `answers_json` longtext NOT NULL,
  `content_hash` varchar(64) NOT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  UNIQUE KEY `org_id_2` (`org_id`,`question_id`,`version_no`),
  KEY `version_question` (`org_id`,`question_id`,`version_no`),
  CONSTRAINT `question_version_ibfk_1` FOREIGN KEY (`org_id`, `question_id`) REFERENCES `question` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `resource`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `resource` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `type` varchar(20) NOT NULL,
  `stage` varchar(16) NOT NULL,
  `available` tinyint(1) NOT NULL DEFAULT '1',
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  CONSTRAINT `resource_ibfk_1` FOREIGN KEY (`org_id`) REFERENCES `organization` (`id`),
  CONSTRAINT `resource_chk_1` CHECK ((`type` in (_utf8mb4'QUESTION',_utf8mb4'PAPER',_utf8mb4'SNAPSHOT',_utf8mb4'ATTEMPT',_utf8mb4'RESULT'))),
  CONSTRAINT `resource_chk_2` CHECK ((`stage` in (_utf8mb4'BUSINESS',_utf8mb4'SPACE')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `resource_attachment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `resource_attachment` (
  `org_id` varchar(36) NOT NULL,
  `resource_id` varchar(36) NOT NULL,
  `part_key` varchar(200) NOT NULL,
  `attachment_id` varchar(36) NOT NULL,
  `purpose` varchar(10) NOT NULL,
  PRIMARY KEY (`org_id`,`resource_id`,`part_key`,`attachment_id`,`purpose`),
  KEY `attachment_resource_holds` (`org_id`,`attachment_id`),
  CONSTRAINT `resource_attachment_ibfk_1` FOREIGN KEY (`org_id`, `resource_id`) REFERENCES `resource` (`org_id`, `id`),
  CONSTRAINT `resource_attachment_ibfk_2` FOREIGN KEY (`org_id`, `attachment_id`) REFERENCES `question_attachment` (`org_id`, `id`),
  CONSTRAINT `resource_attachment_chk_1` CHECK ((`purpose` in (_utf8mb4'BODY',_utf8mb4'ANSWER')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `resource_ref`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `resource_ref` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `space_id` varchar(36) NOT NULL,
  `directory_id` varchar(36) DEFAULT NULL,
  `resource_id` varchar(36) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `org_id_2` (`org_id`,`space_id`,`directory_id`),
  KEY `ref_space` (`org_id`,`space_id`,`id`),
  KEY `ref_resource` (`org_id`,`resource_id`),
  CONSTRAINT `resource_ref_ibfk_1` FOREIGN KEY (`org_id`, `space_id`) REFERENCES `space` (`org_id`, `id`),
  CONSTRAINT `resource_ref_ibfk_2` FOREIGN KEY (`org_id`, `resource_id`) REFERENCES `resource` (`org_id`, `id`),
  CONSTRAINT `resource_ref_ibfk_3` FOREIGN KEY (`org_id`, `space_id`, `directory_id`) REFERENCES `space_directory` (`org_id`, `space_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `resource_retirement`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `resource_retirement` (
  `org_id` varchar(36) NOT NULL,
  `resource_id` varchar(36) NOT NULL,
  `observed_at` timestamp NOT NULL,
  PRIMARY KEY (`org_id`,`resource_id`),
  CONSTRAINT `resource_retirement_ibfk_1` FOREIGN KEY (`org_id`, `resource_id`) REFERENCES `resource` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `role_assignment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `role_assignment` (
  `org_id` varchar(36) NOT NULL,
  `role_id` varchar(36) NOT NULL,
  `member_id` varchar(36) NOT NULL,
  PRIMARY KEY (`org_id`,`role_id`,`member_id`),
  KEY `assignment_member` (`org_id`,`member_id`),
  CONSTRAINT `role_assignment_ibfk_1` FOREIGN KEY (`org_id`, `role_id`) REFERENCES `org_role` (`org_id`, `id`),
  CONSTRAINT `role_assignment_ibfk_2` FOREIGN KEY (`org_id`, `member_id`) REFERENCES `org_member` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `role_capability`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `role_capability` (
  `org_id` varchar(36) NOT NULL,
  `role_id` varchar(36) NOT NULL,
  `code` varchar(40) NOT NULL,
  `allowed` tinyint(1) NOT NULL,
  PRIMARY KEY (`org_id`,`role_id`,`code`),
  CONSTRAINT `role_capability_ibfk_1` FOREIGN KEY (`org_id`, `role_id`) REFERENCES `org_role` (`org_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `role_space_access`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `role_space_access` (
  `org_id` varchar(36) NOT NULL,
  `role_id` varchar(36) NOT NULL,
  `space_id` varchar(36) NOT NULL,
  `access_level` int NOT NULL,
  PRIMARY KEY (`org_id`,`role_id`,`space_id`),
  KEY `org_id` (`org_id`,`space_id`),
  CONSTRAINT `role_space_access_ibfk_1` FOREIGN KEY (`org_id`, `role_id`) REFERENCES `org_role` (`org_id`, `id`),
  CONSTRAINT `role_space_access_ibfk_2` FOREIGN KEY (`org_id`, `space_id`) REFERENCES `space` (`org_id`, `id`),
  CONSTRAINT `role_space_access_chk_1` CHECK ((`access_level` between 0 and 3))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `score_change`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `score_change` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `result_id` varchar(36) NOT NULL,
  `task_id` varchar(36) NOT NULL,
  `position` varchar(200) NOT NULL,
  `leaf_key` varchar(200) NOT NULL,
  `old_score` decimal(12,2) DEFAULT NULL,
  `new_score` decimal(12,2) NOT NULL,
  `old_comment` varchar(2000) NOT NULL,
  `new_comment` varchar(2000) NOT NULL,
  `reason` varchar(2000) NOT NULL,
  `result_revision` bigint NOT NULL,
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `org_id` (`org_id`,`result_id`,`task_id`),
  KEY `score_change_result` (`org_id`,`result_id`,`result_revision`),
  CONSTRAINT `score_change_ibfk_1` FOREIGN KEY (`org_id`, `result_id`, `task_id`) REFERENCES `grading_task` (`org_id`, `result_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `space`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `space` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `name` varchar(200) NOT NULL,
  `description` varchar(2000) NOT NULL DEFAULT '',
  `status` varchar(16) NOT NULL DEFAULT 'ACTIVE',
  `public_read` tinyint(1) NOT NULL DEFAULT '0',
  `revision` bigint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`id`),
  KEY `space_list` (`org_id`,`status`,`id`),
  CONSTRAINT `space_ibfk_1` FOREIGN KEY (`org_id`) REFERENCES `organization` (`id`),
  CONSTRAINT `space_status` CHECK ((`status` in (_utf8mb4'ACTIVE',_utf8mb4'DISABLED',_utf8mb4'DELETED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `space_directory`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `space_directory` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `space_id` varchar(36) NOT NULL,
  `parent_id` varchar(36) DEFAULT NULL,
  `name` varchar(200) NOT NULL,
  `revision` bigint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `org_id` (`org_id`,`space_id`,`id`),
  KEY `directory_parent` (`org_id`,`space_id`,`parent_id`),
  CONSTRAINT `space_directory_ibfk_1` FOREIGN KEY (`org_id`, `space_id`) REFERENCES `space` (`org_id`, `id`),
  CONSTRAINT `space_directory_ibfk_2` FOREIGN KEY (`org_id`, `space_id`, `parent_id`) REFERENCES `space_directory` (`org_id`, `space_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `version_attachment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `version_attachment` (
  `org_id` varchar(36) NOT NULL,
  `version_id` varchar(36) NOT NULL,
  `attachment_id` varchar(36) NOT NULL,
  `purpose` varchar(10) NOT NULL,
  PRIMARY KEY (`org_id`,`version_id`,`attachment_id`,`purpose`),
  KEY `org_id` (`org_id`,`attachment_id`),
  CONSTRAINT `version_attachment_ibfk_1` FOREIGN KEY (`org_id`, `version_id`) REFERENCES `question_version` (`org_id`, `id`),
  CONSTRAINT `version_attachment_ibfk_2` FOREIGN KEY (`org_id`, `attachment_id`) REFERENCES `question_attachment` (`org_id`, `id`),
  CONSTRAINT `version_attachment_chk_1` CHECK ((`purpose` in (_utf8mb4'BODY',_utf8mb4'ANSWER')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
DROP TABLE IF EXISTS `wrong_question`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `wrong_question` (
  `id` varchar(36) NOT NULL,
  `org_id` varchar(36) NOT NULL,
  `account_id` varchar(36) NOT NULL,
  `source_type` varchar(12) NOT NULL,
  `activity_id` varchar(36) NOT NULL,
  `attempt_id` varchar(36) NOT NULL,
  `position` varchar(200) NOT NULL,
  `earned_score` decimal(16,2) NOT NULL,
  `max_score` decimal(16,2) NOT NULL,
  `answer_json` longtext,
  `question_ref_json` text,
  `note` varchar(2000) NOT NULL DEFAULT '',
  `revision` bigint NOT NULL DEFAULT '0',
  `created_at` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `wrong_question_source` (`org_id`,`account_id`,`source_type`,`attempt_id`,`position`),
  KEY `wrong_question_account` (`account_id`),
  KEY `wrong_question_owner` (`org_id`,`account_id`,`id`),
  CONSTRAINT `wrong_question_account` FOREIGN KEY (`account_id`) REFERENCES `account` (`id`),
  CONSTRAINT `wrong_question_org` FOREIGN KEY (`org_id`) REFERENCES `organization` (`id`),
  CONSTRAINT `wrong_question_kind` CHECK ((`source_type` in (_utf8mb4'LEARNING',_utf8mb4'QUIZ',_utf8mb4'EXAM')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;
