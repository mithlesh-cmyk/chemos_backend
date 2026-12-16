package chemos.chem_os.dto;

import java.util.List;

public record SaleDeliveryOrdersResponse(List<SaleDeliveryOrderResponse> deliveryOrders, SaleLiftingSummary summary) {}
