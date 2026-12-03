package com.erainfotechbd.notification_service.persistence;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.erainfotechbd.notification_service.domain.EmailTemplate;

@Repository
public class TemplateRepository {

    private static final RowMapper<EmailTemplate> MAPPER = (rs, i) -> new EmailTemplate(
            rs.getInt("id"),
            rs.getString("type"),
            rs.getString("name"),
            rs.getString("subject"),
            rs.getString("body_html"),
            toList(rs.getArray("variables")),
            rs.getBoolean("active"),
            rs.getObject("created_at", OffsetDateTime.class),
            rs.getObject("updated_at", OffsetDateTime.class));

    private final JdbcTemplate jdbc;

    public TemplateRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<EmailTemplate> findAll() {
        return jdbc.query("SELECT * FROM email_template ORDER BY id", MAPPER);
    }

    public Optional<EmailTemplate> findById(int id) {
        return jdbc.query("SELECT * FROM email_template WHERE id = ?", MAPPER, id).stream().findFirst();
    }

    public Optional<EmailTemplate> findByType(String type) {
        return jdbc.query("SELECT * FROM email_template WHERE type = ?", MAPPER, type.toUpperCase()).stream().findFirst();
    }

    public EmailTemplate insert(String type, String name, String subject, String bodyHtml, List<String> variables) {
        return jdbc.execute((Connection con) -> {
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO email_template (type, name, subject, body_html, variables) VALUES (?,?,?,?,?) RETURNING *")) {
                ps.setString(1, type.toUpperCase());
                ps.setString(2, name);
                ps.setString(3, subject);
                ps.setString(4, bodyHtml);
                ps.setArray(5, con.createArrayOf("text", safeVars(variables)));
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    return MAPPER.mapRow(rs, 0);
                }
            }
        });
    }

    public EmailTemplate update(int id, String type, String name, String subject, String bodyHtml,
                                List<String> variables, boolean active) {
        return jdbc.execute((Connection con) -> {
            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE email_template SET type=?, name=?, subject=?, body_html=?, variables=?, active=?, updated_at=now() WHERE id=? RETURNING *")) {
                ps.setString(1, type.toUpperCase());
                ps.setString(2, name);
                ps.setString(3, subject);
                ps.setString(4, bodyHtml);
                ps.setArray(5, con.createArrayOf("text", safeVars(variables)));
                ps.setBoolean(6, active);
                ps.setInt(7, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return null;
                    return MAPPER.mapRow(rs, 0);
                }
            }
        });
    }

    public void delete(int id) {
        jdbc.update("DELETE FROM email_template WHERE id = ?", id);
    }

    private static Object[] safeVars(List<String> variables) {
        return (variables == null ? List.<String>of() : variables).toArray();
    }

    private static List<String> toList(Array array) throws SQLException {
        if (array == null) return List.of();
        return Arrays.stream((Object[]) array.getArray()).map(String::valueOf).toList();
    }
}
