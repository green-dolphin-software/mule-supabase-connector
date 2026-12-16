create table public.gd_orders (
  id int primary key,
  code text unique not null,
  status text not null default 'open',
  total numeric
);
create function public.gd_add(a int, b int) returns int language sql as 'select a + b';
create schema gd_billing;
create table gd_billing.gd_invoices (id int primary key);
grant usage on schema public, gd_billing to service_role;
grant all on public.gd_orders, gd_billing.gd_invoices to service_role;
grant execute on function public.gd_add(int, int) to service_role;
