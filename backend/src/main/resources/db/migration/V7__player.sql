-- The latest name each Discord user was seen with, for the leaderboards. The daily game stores no
-- names, so a player who only plays it gets a row the next time they open the daily puzzle.
create table player (
    discord_user_id bigint      primary key,
    display_name    text        not null,
    seen_at         timestamptz not null
);

insert into player (discord_user_id, display_name, seen_at)
select distinct on (discord_user_id) discord_user_id, display_name, joined_at
from (
    select discord_user_id, display_name, joined_at from match_player
    union all
    select discord_user_id, display_name, joined_at from match_spectator
) seen
order by discord_user_id, joined_at desc;
