-- A multiplayer match. Its status is not stored: it follows from started_at, the clock and the attempts.
-- started_at is null while the match is in the lobby.
create table match (
    id          bigint generated always as identity primary key,
    code        text        not null unique,
    word_id     bigint      not null references word (id),
    host_id     bigint      not null,
    created_at  timestamptz not null,
    started_at  timestamptz
);
-- Join order is joined_at, with the Discord ID breaking a tie.
create table match_player (
    match_id        bigint      not null references match (id),
    discord_user_id bigint      not null,
    display_name    text        not null,
    joined_at       timestamptz not null,
    primary key (match_id, discord_user_id)
);
-- As in the daily game, marks are recomputed, and the primary key rejects a concurrent double submit.
create table match_attempt (
    match_id        bigint      not null,
    discord_user_id bigint      not null,
    attempt_no      smallint    not null check (attempt_no between 1 and 6),
    letters         text        not null,
    created_at      timestamptz not null,
    primary key (match_id, discord_user_id, attempt_no),
    foreign key (match_id, discord_user_id) references match_player (match_id, discord_user_id)
);
