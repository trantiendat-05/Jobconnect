package com.jobconnect.common.api;

import com.jobconnect.common.service.DomainException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

public final class Paging {
    private Paging() { }

    public static Pageable of(int page, int size, String requestedSort, String defaultSort, Set<String> allowedFields) {
        if (page < 0 || size < 1) throw new DomainException(400, "Tham số phân trang không hợp lệ");
        String value = requestedSort == null || requestedSort.isBlank() ? defaultSort : requestedSort.trim();
        String[] parts = value.split(",", -1);
        if (parts.length > 2 || parts[0].isBlank() || !allowedFields.contains(parts[0])) {
            throw new DomainException(400, "Trường sắp xếp không hợp lệ");
        }
        Sort.Direction direction = Sort.Direction.DESC;
        if (parts.length == 2) {
            try {
                direction = Sort.Direction.fromString(parts[1].trim());
            } catch (IllegalArgumentException exception) {
                throw new DomainException(400, "Thứ tự sắp xếp không hợp lệ");
            }
        }
        return PageRequest.of(page, Math.min(size,100), Sort.by(direction, parts[0]));
    }
}
