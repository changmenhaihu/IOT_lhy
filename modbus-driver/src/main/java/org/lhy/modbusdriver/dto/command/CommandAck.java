package org.lhy.modbusdriver.dto.command;

public record CommandAck(
        String commandId,
        String deviceId,
        String status,
        String errorCode,
        String errorMessage,
        boolean retryable,
        int attempt
) {

    public static CommandAck success(String commandId, String deviceId, int attempt) {
        return new CommandAck(commandId, deviceId, "SUCCESS", null, null, false, attempt);
    }

    public static CommandAck failure(String commandId, String deviceId, int attempt,
                                     String errorCode, String errorMessage, boolean retryable) {
        return new CommandAck(commandId, deviceId, "FAILED", errorCode, errorMessage, retryable, attempt);
    }
}
