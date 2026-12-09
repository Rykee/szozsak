-- Errors the apps report about themselves: crashes, failed requests and failed sign-ins. Each report is kept
-- for 30 days, and goes when the player's account is deleted. A report sent before signing in has no player.
create table client_error (
    id          bigint generated always as identity primary key,
    created_at  timestamptz not null,
    player_id   bigint references player (id) on delete cascade,
    platform    text not null,
    app_version text not null,
    device      text not null,
    kind        text not null,
    message     text not null,
    stack       text not null
);

create index client_error_created_at on client_error (created_at);
create index client_error_player on client_error (player_id);
