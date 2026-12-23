-- Um ano digitado errado (ou de propósito) quebrava as contas da tela.
alter table horas add constraint hora_dia_possivel check (dia between '2000-01-01' and '2099-12-31');
alter table gastos add constraint gasto_dia_possivel check (dia between '2000-01-01' and '2099-12-31');
