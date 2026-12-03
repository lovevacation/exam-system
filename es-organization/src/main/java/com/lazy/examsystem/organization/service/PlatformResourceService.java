package com.lazy.examsystem.organization.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.organization.persistence.PlatformResourceMapper;
import com.lazy.examsystem.organization.persistence.PlatformResourceMapper.File;
import com.lazy.examsystem.organization.persistence.PlatformResourceMapper.Resource;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 管理平台资料的创建、发布与公开读取。 */
@Service
public class PlatformResourceService {
  private final PlatformResourceMapper resources;
  private final OrganizationService organization;

  public PlatformResourceService(
      PlatformResourceMapper resources, OrganizationService organization) {
    this.resources = resources;
    this.organization = organization;
  }

  public List<Resource> publicList(String after, int limit) {
    return list(true, after, limit);
  }

  public Resource publicDetail(String id) {
    var resource = resources.published(id);
    require(resource != null, 404, "平台资源不可用");
    return resource;
  }

  public File publicFile(String id) {
    var file = resources.publishedFile(id);
    require(file != null, 404, "平台资源附件不可用");
    return file;
  }

  public List<Resource> manage(String actor, String after, int limit) {
    organization.platform(actor);
    return list(false, after, limit);
  }

  private List<Resource> list(boolean publishedOnly, String after, int limit) {
    require(limit >= 1 && limit <= 100 && after.length() <= 36, 400, "分页参数不合法");
    return resources.list(publishedOnly, after, limit);
  }

  @Transactional
  public Resource create(
      String actor, String title, String description, String fileName, byte[] fileData) {
    organization.platform(actor);
    require(
        fileName == null
            || (!fileName.isBlank()
                && fileName.length() <= 200
                && fileName.codePoints().noneMatch(Character::isISOControl)),
        400,
        "附件名称不合法");
    require(fileData == null || fileData.length <= 1048576, 413, "附件超过上传大小限制");
    String id = OrganizationService.id();
    resources.insert(id, title.strip(), description.strip(), fileName, fileData, actor);
    organization.auditPlatform(actor, "CREATE_PLATFORM_RESOURCE", id);
    return new Resource(id, title.strip(), description.strip(), false, fileName);
  }

  @Transactional
  public void visibility(String actor, String id, boolean published) {
    organization.platform(actor);
    require(resources.setPublished(id, published) == 1, 404, "平台资源不存在");
    organization.auditPlatform(actor, published ? "PUBLISH_PLATFORM_RESOURCE" : "UNPUBLISH_PLATFORM_RESOURCE", id);
  }
}
