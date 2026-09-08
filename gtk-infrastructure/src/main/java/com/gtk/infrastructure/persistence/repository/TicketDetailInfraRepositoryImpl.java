package com.gtk.infrastructure.persistence.repository;

import com.gtk.domain.model.entity.TicketDetail;
import com.gtk.domain.repository.TicketDetailRepository;
import com.gtk.infrastructure.persistence.mapper.TicketDetailJpaMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * @author LENOVO
 * @project GoTicket
 * @date 3/16/2026
 */
@Service
@Slf4j
public class TicketDetailInfraRepositoryImpl implements TicketDetailRepository {

    // CALL JPA MAPPER

    @Autowired
    private TicketDetailJpaMapper ticketDetailJPAMapper;

    @Override
    public Optional<TicketDetail> findById(Long id) {
        //log.info("Implement Infrastructure : {}", id);
        return ticketDetailJPAMapper.findById(id);
    }
}