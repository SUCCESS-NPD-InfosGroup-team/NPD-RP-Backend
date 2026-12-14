package com.npdinfosgroup.api.notifications.dto.request;

public record UpdateNoticeSettingCommand(String type, UpdateNoticeSettingRequest request, String actor) {
}
