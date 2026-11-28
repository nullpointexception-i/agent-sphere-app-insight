package com.buukle.agent.insight.infra.persistence;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.postgresql.util.PGobject;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Maps a String field to a PostgreSQL {@code jsonb} column.
 *
 * <p>PostgreSQL rejects a plain varchar parameter for jsonb columns, so the value
 * must be wrapped in a {@link PGobject} with type {@code jsonb}. Reads return the
 * raw JSON text.</p>
 */
public class JsonbTypeHandler extends BaseTypeHandler<String> {

    private static final String JSONB = "jsonb";

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        PGobject object = new PGobject();
        object.setType(JSONB);
        object.setValue(parameter);
        ps.setObject(i, object);
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return rs.getString(columnName);
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return rs.getString(columnIndex);
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return cs.getString(columnIndex);
    }
}
