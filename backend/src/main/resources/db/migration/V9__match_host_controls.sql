-- The host picks each match's time limit and number of guesses in the lobby. Matches so far had the
-- old fixed rules, ten minutes and six guesses, which stay the defaults.
alter table match add column time_limit_seconds integer not null default 600
    check (time_limit_seconds between 60 and 1800 and time_limit_seconds % 60 = 0);
alter table match add column max_attempts smallint not null default 6 check (max_attempts between 3 and 10);

alter table match_attempt drop constraint match_attempt_attempt_no_check;
alter table match_attempt add constraint match_attempt_attempt_no_check check (attempt_no between 1 and 10);

-- Players the host removed from the lobby. They cannot join that match again.
create table match_kick (
    match_id  bigint not null references match (id),
    player_id bigint not null,
    primary key (match_id, player_id)
);
