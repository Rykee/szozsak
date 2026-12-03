-- letters holds the Hungarian letters joined by '|', for example 'a|sz|sz|o|ny'.
-- Word.parse reads it back, so the stored form is also valid admin input.
create table word (
    id         bigserial   primary key,
    letters    text        not null unique,
    is_answer  boolean     not null default false,
    created_at timestamptz not null default now(),
    deleted_at timestamptz,
    constraint word_has_five_letters check (cardinality(string_to_array(letters, '|')) = 5)
);
