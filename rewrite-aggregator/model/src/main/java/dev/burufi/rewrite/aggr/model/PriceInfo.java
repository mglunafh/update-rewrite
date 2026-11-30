package dev.burufi.rewrite.aggr.model;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PriceInfo {

    private String productId;
    private BigDecimal amount;
    private String currency;
}
