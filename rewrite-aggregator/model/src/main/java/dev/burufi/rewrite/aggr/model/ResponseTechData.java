package dev.burufi.rewrite.aggr.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ResponseTechData {

    private String requestId;
    private String serviceName;
    private String instanceId;
    private long elapsedMs;
    private String responseCode;
    private String errorMessage;

    public ResponseTechData(
            String requestId,
            String serviceName,
            String instanceId,
            long elapsedMs) {
        this(requestId, serviceName, instanceId, elapsedMs, ResponseCode.OK, null);
    }
}
