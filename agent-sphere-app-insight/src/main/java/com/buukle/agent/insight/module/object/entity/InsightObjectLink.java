package com.buukle.agent.insight.module.object.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Directed relation between two business object keys. */
@Data
@TableName("insight_object_link")
public class InsightObjectLink {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private String packCode;
    private String relationCode;
    private String fromType;
    private String fromKey;
    private String toType;
    private String toKey;
    private String sourceTable;
    private LocalDate validFrom;
    private LocalDate validTo;
    private Boolean deleteFlag;
    private LocalDateTime createdAt;
}
