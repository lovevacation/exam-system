package com.lazy.examsystem.pojo.runTime;

import com.lazy.examsystem.pojo.enums.ProfileRole;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class ProfileStatus {
    private ProfileRole role;
    private List<String> permissions;
}
