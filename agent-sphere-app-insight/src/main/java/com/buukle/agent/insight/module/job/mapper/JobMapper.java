package com.buukle.agent.insight.module.job.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.buukle.agent.insight.module.job.entity.Job;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface JobMapper extends BaseMapper<Job> {

    /** Locks a small batch of queued jobs; callers must run this inside a transaction. */
    @Select("""
            SELECT id FROM insight_job
            WHERE status = 'QUEUED'
              AND (locked_until IS NULL OR locked_until < CURRENT_TIMESTAMP
                   OR (type = 'MONTHLY_REPORT' AND locked_by = #{localOwner}))
            ORDER BY id
            LIMIT #{limit}
            FOR UPDATE SKIP LOCKED
            """)
    List<Long> selectClaimableIds(@Param("limit") int limit, @Param("localOwner") String localOwner);

    /** Releases jobs whose worker disappeared before finishing. */
    @Update("""
            UPDATE insight_job
            SET status = 'QUEUED', locked_by = NULL, locked_until = NULL
            WHERE status = 'RUNNING' AND locked_until < CURRENT_TIMESTAMP
            """)
    int releaseStale();
}
