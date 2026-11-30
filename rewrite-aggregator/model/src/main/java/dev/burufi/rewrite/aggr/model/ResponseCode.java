package dev.burufi.rewrite.aggr.model;

public final class ResponseCode {

    public static final String OK = "OK";
    public static final String TIMEOUT = "TIMEOUT";
    public static final String CIRCUIT_OPEN = "CIRCUIT_OPEN";
    public static final String CONNECTION_ERROR = "CONNECTION_ERROR";
    public static final String HTTP_ERROR = "HTTP_ERROR";
    public static final String UNKNOWN = "UNKNOWN";

    private ResponseCode() {
    }
}
