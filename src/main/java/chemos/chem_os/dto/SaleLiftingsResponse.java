package chemos.chem_os.dto;

import java.util.List;

public record SaleLiftingsResponse(List<SaleLiftingResponse> liftings, SaleLiftingSummary summary) {}
