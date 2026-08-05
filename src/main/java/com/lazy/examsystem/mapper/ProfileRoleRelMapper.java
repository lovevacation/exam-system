package com.lazy.examsystem.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lazy.examsystem.pojo.entity.ProfileRoleRel;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ProfileRoleRelMapper extends BaseMapper<ProfileRoleRel> {

    @Select("SELECT DISTINCT p.code FROM profile_role_rel prr " +
            "JOIN role_permission_rel rpr ON prr.role_id = rpr.role_id " +
            "JOIN permission p ON rpr.permission_id = p.id " +
            "WHERE prr.profile_id = #{profileId} AND prr.profile_type = #{profileType}")
    List<String> selectPermissions(@Param("profileId") Long profileId,
                                   @Param("profileType") String profileType);

    @Select("SELECT DISTINCT prr.role_id FROM profile_role_rel prr " +
            "WHERE prr.profile_id = #{profileId} AND prr.profile_type = #{profileType}")
    List<Long> selectRoleIds(@Param("profileId") Long profileId,
                             @Param("profileType") String profileType);

    @Select("SELECT DISTINCT p.code FROM role_permission_rel rpr " +
            "JOIN permission p ON rpr.permission_id = p.id " +
            "WHERE rpr.role_id = #{roleId}")
    List<String> selectPermissionsForRole(@Param("roleId") Long roleId);
}
