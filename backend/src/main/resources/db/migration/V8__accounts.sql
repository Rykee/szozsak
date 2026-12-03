-- Players become accounts of our own. Discord, Google, Facebook and a username with a password are ways into
-- an account, and a guest's account has none of them. Every account so far came from Discord. Its id stays
-- the Discord snowflake, so no game data is rewritten. New accounts take small ids from a sequence:
-- snowflakes are above 10^15, so the two never meet.
alter table attempt rename column discord_user_id to player_id;
alter table match_player rename column discord_user_id to player_id;
alter table match_attempt rename column discord_user_id to player_id;
alter table match_spectator rename column discord_user_id to player_id;
alter table match_reaction rename column discord_user_id to player_id;
alter table player rename column discord_user_id to id;
alter table player rename column seen_at to created_at;

-- Daily-only players were never given a name.
insert into player (id, display_name, created_at)
select known.id, 'Játékos', now()
from (
    select player_id as id from attempt
    union select player_id from match_player
    union select player_id from match_spectator
    union select player_id from match_reaction
    union select host_id from match
) known
where not exists (select 1 from player p where p.id = known.id);

create sequence player_id_seq start with 1 owned by player.id;
alter table player alter column id set default nextval('player_id_seq');

-- A login with Discord, Google or Facebook: the provider's id of the person, and the account it opens.
create table login_identity (
    provider   text        not null check (provider in ('DISCORD', 'GOOGLE', 'FACEBOOK')),
    subject    text        not null,
    player_id  bigint      not null references player (id) on delete cascade,
    created_at timestamptz not null,
    primary key (provider, subject)
);
create index login_identity_by_player on login_identity (player_id);

insert into login_identity (provider, subject, player_id, created_at)
select 'DISCORD', id::text, id, now() from player;

-- A username and password. Usernames are unique whatever their case. An email address with verification
-- and resets would sit beside the username here.
create table password_login (
    player_id     bigint      primary key references player (id) on delete cascade,
    username      text        not null,
    password_hash text        not null,
    created_at    timestamptz not null
);
create unique index password_login_username on password_login (lower(username));

-- A signed-in device. Only the token's SHA-256 is kept, so the table alone signs nobody in.
create table session (
    token_hash   bytea       primary key,
    player_id    bigint      not null references player (id) on delete cascade,
    created_at   timestamptz not null,
    last_used_at timestamptz not null
);
create index session_by_player on session (player_id);
