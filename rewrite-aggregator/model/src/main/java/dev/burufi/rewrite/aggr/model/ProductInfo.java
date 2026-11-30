package dev.burufi.rewrite.aggr.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProductInfo {

    private String id;
    private String name;
    private String description;
    private String category;
}
