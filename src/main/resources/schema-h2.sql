-- Generated from the entity model with Hibernate schema export, then committed.
-- Regenerate with: mvn spring-boot:run -Dspring-boot.run.arguments="--spring.jpa.hibernate.ddl-auto=none --spring.sql.init.mode=never --spring.jpa.properties.jakarta.persistence.schema-generation.scripts.action=create --spring.jpa.properties.jakarta.persistence.schema-generation.scripts.create-target=target/generated-schema.sql --spring.jpa.properties.jakarta.persistence.schema-generation.scripts.create-source=metadata"

-- The in memory database outlives a Spring context reload, so the schema
-- script recreates it from scratch rather than failing on existing tables.
drop all objects;

create sequence entity_seq start with 10000 increment by 50;
create table allergen (version integer not null, id bigint not null, code varchar(32) not null unique, name varchar(64) not null, primary key (id));
create table app_user (locked boolean not null, version integer not null, id bigint not null, locale varchar(8), theme varchar(20), dark_mode boolean, first_name varchar(80) not null, last_name varchar(80) not null, email varchar(160) not null unique, avatar_path varchar(255), password_hash varchar(255) not null, role enum ('ADMIN','BAKER','BARISTA') not null, primary key (id));
create table bakery_details (version integer not null, id bigint not null, footer_markdown varchar(2000), header_markdown varchar(2000), primary key (id));
create table category (display_order integer not null check ((display_order>=0)), version integer not null, id bigint not null, icon_name varchar(64), name varchar(64) not null unique, slug varchar(64) not null unique, primary key (id));
create table customer (country varchar(2), marketing_opt_in boolean not null, version integer not null, created_at timestamp(6) with time zone not null, id bigint not null, postal_code varchar(16), vat_id varchar(20), phone varchar(32), first_name varchar(80) not null, last_name varchar(80) not null, city varchar(96), email varchar(160) not null unique, street varchar(160), notes varchar(500), primary key (id));
create table invoice (country varchar(2), due_at date not null, gross_cents integer not null check ((gross_cents>=0)), issued_at date not null, net_cents integer not null check ((net_cents>=0)), paid boolean not null, vat_cents integer not null check ((vat_cents>=0)), version integer not null, id bigint not null, order_id bigint not null unique, paid_at timestamp(6) with time zone, number varchar(16) not null unique, postal_code varchar(16), vat_id varchar(20), city varchar(96), billing_email varchar(160) not null, billing_name varchar(160) not null, street varchar(160), void_reason varchar(200), status enum ('ISSUED','PAID','VOID') not null, primary key (id));
create table invoice_line (gross_cents integer not null check ((gross_cents>=0)), net_cents integer not null check ((net_cents>=0)), position integer, quantity integer not null check ((quantity>=1)), unit_price_cents integer not null check ((unit_price_cents>=0)), vat_cents integer not null check ((vat_cents>=0)), vat_rate_percent integer not null check ((vat_rate_percent>=0)), version integer not null, id bigint not null, invoice_id bigint, description varchar(200) not null, primary key (id));
create table location_closed_weekday (location_id bigint not null, day_of_week enum ('FRIDAY','MONDAY','SATURDAY','SUNDAY','THURSDAY','TUESDAY','WEDNESDAY'));
create table order_history_item (position integer, version integer not null, created_by_id bigint, id bigint not null, order_id bigint, timestamp timestamp(6) with time zone not null, detail varchar(120), message varchar(1000) not null, new_state enum ('CANCELLED','CONFIRMED','IN_PREPARATION','NEW','PICKED_UP','PROBLEM','READY'), primary key (id));
create table order_item (position integer, vat_rate_percent integer not null check ((vat_rate_percent>=0)), quantity integer not null check ((quantity<=99) and (quantity>=1)), unit_price_cents integer not null check ((unit_price_cents>=0)), version integer not null, id bigint not null, order_id bigint, product_id bigint not null, comment varchar(255), vat_rate enum ('STANDARD','REDUCED','SUPER_REDUCED','ZERO') not null, primary key (id));
create table order_message (from_staff boolean not null, position integer, read_by_staff boolean not null, version integer not null, author_id bigint, id bigint not null, order_id bigint, sent_at timestamp(6) with time zone not null, author_name varchar(160) not null, text varchar(2000) not null, primary key (id));
create table order_message_attachment (position integer, version integer not null, id bigint not null, message_id bigint, size_bytes bigint not null check ((size_bytes<=2097152)), content_type varchar(64) not null, filename varchar(255) not null, data blob not null, primary key (id));
create table orders (pickup_date date not null, pickup_time time(0) not null, total_gross_cents integer not null, total_net_cents integer not null, total_vat_cents integer not null, version integer not null, assigned_baker_id bigint, created_by_id bigint, customer_id bigint not null, id bigint not null, pickup_location_id bigint not null, placed_at timestamp(6) with time zone not null, reference varchar(20) not null unique, tracking_token varchar(32) not null, customer_note varchar(500), internal_note varchar(500), channel enum ('COUNTER','EMAIL','ONLINE','PHONE') not null, state enum ('CANCELLED','CONFIRMED','IN_PREPARATION','NEW','PICKED_UP','PROBLEM','READY') not null, primary key (id));
create table pickup_closure (date date not null, from_time time(0), to_time time(0), version integer not null, whole_day boolean not null, id bigint not null, location_id bigint, reason varchar(120) not null, kind enum ('HOLIDAY','MAINTENANCE') not null, primary key (id));
create table pickup_location (active boolean not null, closes_at time(0) not null, country varchar(2), opens_at time(0) not null, second_closes_at time(0), second_opens_at time(0), version integer not null, id bigint not null, postal_code varchar(16), city varchar(96), name varchar(96) not null unique, street varchar(160), primary key (id));
create table product (available boolean not null, daily_capacity integer check ((daily_capacity>=0)), featured boolean not null, lead_time_days integer not null check ((lead_time_days>=0) and (lead_time_days<=14)), price_cents integer not null check ((price_cents<=100000) and (price_cents>=1)), sort_order integer not null, stock_today integer not null check ((stock_today>=0)), version integer not null, category_id bigint not null, id bigint not null, name varchar(128) not null unique, slug varchar(128) not null unique, description_markdown varchar(4000), image_path varchar(255), vat_rate enum ('STANDARD','REDUCED','SUPER_REDUCED','ZERO') not null, primary key (id));
create table product_allergen (allergen_id bigint not null, product_id bigint not null, primary key (allergen_id, product_id));
create table product_weekday (product_id bigint not null, day_of_week enum ('FRIDAY','MONDAY','SATURDAY','SUNDAY','THURSDAY','TUESDAY','WEDNESDAY'));
create table product_image (version integer not null, id bigint not null, product_id bigint not null unique, size_bytes bigint not null check ((size_bytes<=2097152)), content_type varchar(64) not null, filename varchar(255) not null, data blob not null, primary key (id));
create table vat_rate_setting (percent integer not null check ((percent>=0) and (percent<=100)), version integer not null, id bigint not null, rate enum ('STANDARD','REDUCED','SUPER_REDUCED','ZERO') not null unique, primary key (id));
create index idx_order_pickup_date on orders (pickup_date);
create index idx_order_state on orders (state);
alter table if exists invoice add constraint FKthf5w8xuexpjinfl7xheakhqn foreign key (order_id) references orders;
alter table if exists invoice_line add constraint FKfnwks1ouvwbttl0fklxsem7ik foreign key (invoice_id) references invoice;
alter table if exists location_closed_weekday add constraint FKca2dxpix20qhjgfabfl0m3aa0 foreign key (location_id) references pickup_location;
alter table if exists order_history_item add constraint FK7hsnjut1okjca2ipujju3455u foreign key (created_by_id) references app_user;
alter table if exists order_history_item add constraint FKbarwj8xayk5s7orq99wftegev foreign key (order_id) references orders;
alter table if exists order_item add constraint FK551losx9j75ss5d6bfsqvijna foreign key (product_id) references product;
alter table if exists order_item add constraint FKt4dc2r9nbvbujrljv3e23iibt foreign key (order_id) references orders;
alter table if exists order_message add constraint FK8wekholu9korbipquc91xk51b foreign key (author_id) references app_user;
alter table if exists order_message add constraint FKce98yuv4i0pb0m57l0i5x3vxf foreign key (order_id) references orders;
alter table if exists order_message_attachment add constraint FKblktimv8qhcp3m80cd2g9piit foreign key (message_id) references order_message;
alter table if exists orders add constraint FKfc5k470rx5bd2yp5r868a9pr5 foreign key (assigned_baker_id) references app_user;
alter table if exists orders add constraint FKhv1qg02ldvpl0aynxb7ksr9wr foreign key (created_by_id) references app_user;
alter table if exists orders add constraint FK624gtjin3po807j3vix093tlf foreign key (customer_id) references customer;
alter table if exists orders add constraint FK8sd70k1ty17jb2yspt0u3eaid foreign key (pickup_location_id) references pickup_location;
alter table if exists pickup_closure add constraint FKhglgljncyo86b19figyfgh3jv foreign key (location_id) references pickup_location;
alter table if exists product add constraint FK1mtsbur82frn64de7balymq9s foreign key (category_id) references category;
alter table if exists product_allergen add constraint FK7r348ixuvt0nuesl9aecvpg30 foreign key (allergen_id) references allergen;
alter table if exists product_allergen add constraint FKlkxjtno4ygi08713h7i0aog7a foreign key (product_id) references product;
alter table if exists product_weekday add constraint FK269gmssns9u5pnu0gyp37ui1t foreign key (product_id) references product;
alter table if exists product_image add constraint FK6oo0cvcdtb6qmwsga468uuukk foreign key (product_id) references product;

-- Everything the assistant is allowed to see, and nothing else.
--
-- The grid and chart controllers hand a model the ability to compose SQL, so
-- what it can reach is decided here rather than in a prompt. These views leave
-- out every tracking token, every password hash, the internal notes, the
-- customer's own words, the addresses, the phone numbers and the blobs. A
-- query that succeeds completely still cannot read any of them.
-- See specs/06-ai.md, "What the assistant may query".

create view ai_orders as
select o.id as order_id, o.reference, o.state, o.channel, o.pickup_date,
       -- Text, not TIME: the grid controller formats a value by calling
       -- java.sql.Time.toInstant(), which the JDK always refuses.
       -- See specs/FEEDBACK-25.3.md.
       cast(o.pickup_time as varchar) as pickup_time,
       o.placed_at, o.total_gross_cents, o.total_net_cents,
       l.name as pickup_location, c.id as customer_id,
       c.first_name || ' ' || c.last_name as customer_name
from orders o
join pickup_location l on l.id = o.pickup_location_id
join customer c on c.id = o.customer_id;

create view ai_order_lines as
select i.order_id, o.reference, o.pickup_date, p.name as product, cat.name as category,
       i.quantity, i.unit_price_cents, i.comment
from order_item i
join orders o on o.id = i.order_id
join product p on p.id = i.product_id
join category cat on cat.id = p.category_id;

create view ai_products as
select p.id as product_id, p.name, p.price_cents, p.available, p.lead_time_days,
       cat.name as category
from product p
join category cat on cat.id = p.category_id;
