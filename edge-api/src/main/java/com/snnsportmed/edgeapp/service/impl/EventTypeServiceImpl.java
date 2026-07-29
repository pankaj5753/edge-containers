package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.entity.EventType;
import com.snnsportmed.edgeapp.repository.EventTypeRepository;
import com.snnsportmed.edgeapp.service.EventTypeService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class EventTypeServiceImpl implements EventTypeService {

    private final EventTypeRepository eventTypeRepository;

    @Override
    public List<EventType> getAllEventTypes() {
        return eventTypeRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
    }
}
