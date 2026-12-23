package com.ticket.shared.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public class BulkIdsRequest {

    @NotEmpty(message = "Danh sách ID không được để trống")
    @Size(max = 200, message = "Tối đa 200 bản ghi mỗi lần thao tác hàng loạt")
    private List<@NotNull(message = "ID không được null") Long> ids;

    public List<Long> getIds() {
        return ids;
    }

    public void setIds(List<Long> ids) {
        this.ids = ids;
    }
}
