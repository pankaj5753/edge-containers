package com.snnsportmed.edgeapp.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;


@Data
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "event_type")
@EqualsAndHashCode(callSuper = false)
public class EventType extends BaseEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = -1823482587199091398L;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "message_template", nullable = false, length = 1000)
    private String messageTemplate;

}
