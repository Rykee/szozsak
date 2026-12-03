-- Test players 1 to 40, named "Player N", each signed in by the bearer token "player-N". Their sessions are
-- dated far ahead, so a test clock never finds them idle. New accounts count up from 1001.
insert into player (id, display_name, created_at)
select n, 'Player ' || n, now() from generate_series(1, 40) n
on conflict (id) do nothing;

insert into session (token_hash, player_id, created_at, last_used_at)
select sha256(convert_to('player-' || n, 'UTF8')), n, now(), timestamptz '2100-01-01'
from generate_series(1, 40) n
on conflict (token_hash) do nothing;

select setval('player_id_seq', greatest(1000, (select last_value from player_id_seq)));
