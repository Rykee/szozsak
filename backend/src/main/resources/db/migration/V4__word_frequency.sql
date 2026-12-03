-- Relative frequency in running text (wordfreq), between 0 and 1. The daily pick weights by it.
-- Null means unknown, and the pick treats it as 1e-6 (Zipf 3).
alter table word add column frequency double precision check (frequency > 0 and frequency <= 1);
