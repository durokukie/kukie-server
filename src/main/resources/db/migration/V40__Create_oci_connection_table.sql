create table tbl_oci_connection(
    id uuid primary key,
    team_id uuid not null references tbl_team(id),
    created_by uuid not null references tbl_user(id),
    tenancy_id varchar(255) not null,
    home_region varchar(50) not null,
    regions varchar(1000) not null,
    domain_url varchar(255) not null,
    compartment_id varchar(255) not null,
    service_user_id varchar(255) not null,
    client_id varchar(255) not null,
    client_secret text not null,
    trust_id varchar(255) not null,
    connected_at timestamp not null,
    created_at timestamp not null,
    updated_at timestamp not null,
    constraint uk_oci_connection_team_tenancy unique (team_id, tenancy_id)
);
