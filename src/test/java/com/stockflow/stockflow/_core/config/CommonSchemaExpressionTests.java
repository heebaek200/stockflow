package com.stockflow.stockflow._core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;

class CommonSchemaExpressionTests {
    private static final String EXPECTED = "CHECK (signup_method IN ('EMAIL', 'NAVER', 'GOOGLE'))";

    @Test
    void acceptsSameAsciiCodesWithRdsLatin1LiteralForms() throws SQLException {
        assertThat(matches("(`signup_method` in (_latin1\\'EMAIL\\',_latin1\\'NAVER\\',_latin1\\'GOOGLE\\'))"))
                .isTrue();
        assertThat(matches("(`signup_method` in (_latin1'EMAIL',_latin1'NAVER',_latin1'GOOGLE'))"))
                .isTrue();
    }

    @Test
    void rejectsDifferentAllowedCodesWithRdsLatin1Literals() throws SQLException {
        assertThat(matches("(`signup_method` in (_latin1\\'EMAIL\\',_latin1\\'NAVER\\',_latin1\\'OTHER\\'))"))
                .isFalse();
    }

    @Test
    void doesNotNormalizeNonAsciiLatin1LiteralsAsBusinessCodes() {
        assertThatThrownBy(() -> matches("(`signup_method` in (_latin1'CAF\u00c9'))"))
                .isInstanceOf(IllegalStateException.class);
    }

    private boolean matches(String clause) throws SQLException {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet result = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(result);
        when(result.next()).thenReturn(true);
        when(result.getString(1)).thenReturn(clause);
        return CommonSchema.matchesConstraint(connection, "owner", "chk_owner_signup_method_code", EXPECTED);
    }
}
