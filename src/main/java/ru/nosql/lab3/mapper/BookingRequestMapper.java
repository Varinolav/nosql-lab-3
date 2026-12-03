package ru.nosql.lab3.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import ru.nosql.lab3.domain.mongo.BookingRequest;
import ru.nosql.lab3.domain.RequestHistoryEntry;
import ru.nosql.lab3.dto.RequestDto;

import java.util.List;

@Mapper(componentModel = "spring")
public interface BookingRequestMapper {

    @Mapping(target = "history", source = "history")
    RequestDto toDto(BookingRequest request, List<RequestHistoryEntry> history);
}
