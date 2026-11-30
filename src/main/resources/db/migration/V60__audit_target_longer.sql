-- A trilha do console (V51) guardava só 100 letras no "em quê". As ações de preço (V59) registram
-- o "de → para" e o motivo, que passam disso — e o registro inteiro se perdia. 500 cabe com folga.
alter table platform_access_log alter column target type varchar(500);
