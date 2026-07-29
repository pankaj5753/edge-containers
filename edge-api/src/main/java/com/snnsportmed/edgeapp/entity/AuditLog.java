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
@Table(name = "local_audit_log")
@EqualsAndHashCode(callSuper = false)
public class AuditLog extends BaseEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = -1823482587199091399L;

    @Column(name = "event_type", nullable = false)
    private Integer eventtype;

    @Column(name = "actor")
    private String actor;

    @Column(name = "source_ip", length = 45)
    private String sourceip;

    @Column(name = "message", nullable = false)
    private String message;

}
