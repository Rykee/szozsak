-- One row per calendar day in the configured zone. The puzzle number is derived from the date.
create table daily_puzzle (
    puzzle_date date   primary key,
    word_id     bigint not null references word (id)
);
