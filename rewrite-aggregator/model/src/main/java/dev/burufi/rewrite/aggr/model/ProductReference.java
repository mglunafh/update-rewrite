package dev.burufi.rewrite.aggr.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProductReference {

    private String productId;
    private String name;
}
