-- Marks are not stored: they are recomputed from the guess and the day's fixed answer.
-- The primary key caps a player at one row per attempt number, so a concurrent double submit
-- of the same attempt fails instead of exceeding six attempts.
create table attempt (
    puzzle_date     date        not null references daily_puzzle (puzzle_date),
    discord_user_id bigint      not null,
    attempt_no      smallint    not null check (attempt_no between 1 and 6),
    letters         text        not null,
    created_at      timestamptz not null default now(),
    primary key (puzzle_date, discord_user_id, attempt_no)
);
