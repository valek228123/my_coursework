package by.bsuir.contracts.server.api;

import by.bsuir.contracts.common.json.JsonUtil;
import by.bsuir.contracts.server.domain.AppUser;
import by.bsuir.contracts.server.domain.Contract;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

public final class ResponseBodies {

    private ResponseBodies() {
    }

    public static JsonNode userBrief(AppUser u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.getId());
        m.put("username", u.getUsername());
        m.put("role", u.getRole().name());
        m.put("active", u.isActive());
        return JsonUtil.mapper().valueToTree(m);
    }

    public static JsonNode contract(Contract c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("number", c.getNumber());
        m.put("title", c.getTitle());
        m.put("endDate", c.getEndDate().toString());
        m.put("status", c.getStatus().name());
        m.put("createdById", c.getCreatedBy() != null ? c.getCreatedBy().getId() : null);
        m.put("createdByUsername", c.getCreatedBy() != null ? c.getCreatedBy().getUsername() : "");
        return JsonUtil.mapper().valueToTree(m);
    }
}

