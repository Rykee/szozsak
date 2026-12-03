-- The Discord Activity instance a match was created in. It is an opaque id the client supplies and
-- nothing verifies it. Null for a match created outside an instance.
alter table match add column discord_instance_id text;
create index match_instance on match (discord_instance_id, created_at desc);

-- A match has at most one follow-up. The unique constraint is what guarantees it.
alter table match add column rematch_of bigint unique references match (id);

-- History reads the matches one player took part in.
create index match_player_by_user on match_player (discord_user_id);

-- Someone who joined after the start. Spectators never play and are not in the ranking.
create table match_spectator (
    match_id        bigint      not null references match (id),
    discord_user_id bigint      not null,
    display_name    text        not null,
    joined_at       timestamptz not null,
    primary key (match_id, discord_user_id)
);

-- emoji is one of the Reaction whitelist. Clients show the ones newer than the last id they saw.
create table match_reaction (
    id              bigint generated always as identity primary key,
    match_id        bigint      not null references match (id),
    discord_user_id bigint      not null,
    emoji           text        not null,
    created_at      timestamptz not null
);
create index match_reaction_by_match on match_reaction (match_id, id);
-- The rate limit reads a user's latest reaction.
create index match_reaction_by_user on match_reaction (discord_user_id, id);
