package com.snnsportmed.edgeapp.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserDetails {
    private String username;

    @JsonProperty("display_name")
    private String displayname;

    private String email;

    private String[] groups;

    @JsonProperty("employee_id")
    private String employeeid;

}
