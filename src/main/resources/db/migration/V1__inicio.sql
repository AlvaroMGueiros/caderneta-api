create extension if not exists btree_gist;

-- Papel que o app usa no dia a dia. Não é dono de nada, então obedece às regras por negócio.
do $$
begin
  if not exists (select from pg_roles where rolname = 'caderneta_app') then
    create role caderneta_app nologin;
  end if;
  execute format('grant caderneta_app to %I', current_user);
end $$;

/* ---------- quem entra ---------- */

create table negocios (
  id        uuid primary key default gen_random_uuid(),
  nome      text not null check (length(nome) between 1 and 80),
  ramo      text not null check (ramo in ('clinica', 'barbearia', 'pet', 'estudio')),
  link      text not null constraint negocio_link_unico unique,
  abre      int  not null default 480,
  fecha     int  not null default 1140,
  meta      numeric(12, 2) check (meta > 0),
  fuso      text not null default 'America/Recife',
  criado_em timestamptz not null default now(),
  check (abre >= 0 and abre < fecha and fecha <= 1440)
);

create table usuarios (
  id         uuid primary key default gen_random_uuid(),
  negocio_id uuid not null references negocios on delete cascade,
  email      text not null constraint usuario_email_unico unique check (email = lower(email)),
  senha_hash text not null,
  criado_em  timestamptz not null default now()
);

create table sessoes (
  -- só o resumo do código: quem ler esta tabela não consegue entrar com ele
  codigo_hash bytea primary key,
  usuario_id  uuid not null references usuarios on delete cascade,
  vence_em    timestamptz not null
);
create index on sessoes (usuario_id);

/* ---------- cadastros ---------- */
-- As chaves (negocio_id, id) impedem um horário de apontar pra cadastro de outro negócio.

create table servicos (
  id         uuid primary key default gen_random_uuid(),
  negocio_id uuid not null references negocios on delete cascade,
  nome       text not null,
  min        int  not null check (min between 5 and 720),
  preco      numeric(10, 2) not null check (preco >= 0),
  criado_em  timestamptz not null default clock_timestamp(),
  unique (negocio_id, id)
);

create table profissionais (
  id         uuid primary key default gen_random_uuid(),
  negocio_id uuid not null references negocios on delete cascade,
  nome       text not null,
  papel      text not null default '',
  comissao   numeric(5, 4) not null check (comissao between 0 and 1),
  dias       smallint[] not null check (cardinality(dias) > 0 and dias <@ '{0,1,2,3,4,5,6}'::smallint[]),
  criado_em  timestamptz not null default clock_timestamp(),
  unique (negocio_id, id)
);

create table clientes (
  id         uuid primary key default gen_random_uuid(),
  negocio_id uuid not null references negocios on delete cascade,
  nome       text not null,
  tel        text not null default '' check (tel ~ '^[0-9]{0,11}$'),
  nota       text not null default '',
  extra      text,
  criado_em  timestamptz not null default clock_timestamp(),
  unique (negocio_id, id)
);
create unique index cliente_tel_unico on clientes (negocio_id, tel) where tel <> '';

/* ---------- agenda ---------- */

create table horas (
  id         uuid primary key default gen_random_uuid(),
  negocio_id uuid not null references negocios on delete cascade,
  cliente_id uuid not null,
  servico_id uuid not null,
  prof_id    uuid not null,
  dia        date not null,
  ini        int  not null check (ini >= 0),
  min        int  not null check (min > 0),
  -- preço e comissão da época: mudar a tabela depois não mexe no passado
  preco      numeric(10, 2) not null check (preco >= 0),
  comissao   numeric(5, 4) not null check (comissao between 0 and 1),
  status     text not null default 'marcado' check (status in ('marcado', 'chegou', 'feito', 'faltou', 'cancelado')),
  pag        text check (pag in ('Pix', 'Cartão', 'Dinheiro')),
  pelo_link  boolean not null default false,
  criado_em  timestamptz not null default clock_timestamp(),
  check (ini + min <= 1440),
  check ((status = 'feito') = (pag is not null)),
  constraint hora_cliente foreign key (negocio_id, cliente_id) references clientes (negocio_id, id),
  constraint hora_servico foreign key (negocio_id, servico_id) references servicos (negocio_id, id),
  constraint hora_prof foreign key (negocio_id, prof_id) references profissionais (negocio_id, id),
  -- o próprio banco recusa duas pessoas ao mesmo tempo com o mesmo profissional
  constraint hora_sem_choque exclude using gist (
    prof_id with =, dia with =, int4range(ini, ini + min) with &&
  ) where (status not in ('cancelado', 'faltou'))
);
create index on horas (negocio_id, dia);
create index on horas (negocio_id, cliente_id);

create table gastos (
  id         uuid primary key default gen_random_uuid(),
  negocio_id uuid not null references negocios on delete cascade,
  dia        date not null,
  descricao  text not null,
  valor      numeric(10, 2) not null check (valor > 0),
  criado_em  timestamptz not null default clock_timestamp()
);
create index on gastos (negocio_id, dia);

/* ---------- cada negócio só vê o que é dele ---------- */

grant select, insert, update, delete on negocios, usuarios, sessoes, servicos, profissionais, clientes, horas, gastos to caderneta_app;

create function negocio_atual() returns uuid language sql stable
  as $$ select nullif(current_setting('app.negocio', true), '')::uuid $$;

do $$
declare t text;
begin
  foreach t in array array['servicos', 'profissionais', 'clientes', 'horas', 'gastos'] loop
    execute format('alter table %I enable row level security', t);
    execute format('create policy do_negocio on %I to caderneta_app using (negocio_id = negocio_atual()) with check (negocio_id = negocio_atual())', t);
  end loop;
end $$;

-- achar o negócio pelo link é público; mudar, só o próprio
alter table negocios enable row level security;
create policy ver on negocios for select to caderneta_app using (true);
create policy criar on negocios for insert to caderneta_app with check (true);
create policy mudar on negocios for update to caderneta_app using (id = negocio_atual());
