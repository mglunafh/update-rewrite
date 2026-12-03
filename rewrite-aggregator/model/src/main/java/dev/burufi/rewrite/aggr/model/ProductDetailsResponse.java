package dev.burufi.rewrite.aggr.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProductDetailsResponse {

    private ResponseSection<ProductReference> resolution;
    private ResponseSection<ProductInfo> product;
    private ResponseSection<PriceInfo> price;
    private ResponseSection<AvailabilityInfo> availability;
    private ResponseTechData techData;
}
