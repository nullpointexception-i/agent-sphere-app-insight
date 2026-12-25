package com.buukle.agent.insight.module.report.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.mapper.ReportMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** History stays metadata-only; frozen bodies load by id (regression ticket 09). */
class ReportServiceTest {

    @BeforeAll
    static void initLambdaCache() {
        // Inspecting the emitted wrapper needs the MyBatis-Plus column cache, normally built at boot.
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                Report.class);
    }

    @Test
    void historySelectOmitsSnapshotColumns() {
        ReportMapper mapper = mock(ReportMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of());
        ReportService service = new ReportService(mapper);

        service.list(1L, null, null);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<Report>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).selectList(captor.capture());
        String sqlSelect = captor.getValue().getSqlSelect();
        assertThat(sqlSelect).contains("period").contains("perspective");
        assertThat(sqlSelect).doesNotContain("json_body").doesNotContain("html_body");
    }

    @Test
    void getReturnsTheFrozenBody() {
        ReportMapper mapper = mock(ReportMapper.class);
        Report row = new Report();
        row.setId(9L);
        row.setPeriod("2026-10");
        row.setPerspective("dept_D00");
        row.setJsonBody("{\"chapters\":[]}");
        when(mapper.selectOne(any())).thenReturn(row);

        ReportVO vo = new ReportService(mapper).get(9L, 1L);

        assertThat(vo.jsonBody()).isEqualTo("{\"chapters\":[]}");
    }
}
