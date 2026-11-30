package dev.burufi.rewrite.aggr.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AvailabilityInfo {

    private String productId;
    private int quantity;
    private boolean inStock;
}
