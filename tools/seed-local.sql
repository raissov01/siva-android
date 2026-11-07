-- Local-only sample events for the debug build's screenshots (database studenthub_mobile). Never run against prod.
insert into events (title_kk, title_ru, desc_kk, desc_ru, cat, starts_at, ends_at, university, place_text, status)
select * from (values
  ('Career Day ҚазАТУ', 'Career Day КазАТУ', 'Жұмыс берушілермен кездесу: вакансиялар, тағылымдама, түйіндеме кеңесі.', 'Встреча с работодателями: вакансии, стажировки, разбор резюме.',
   'career', now() + interval '2 days', now() + interval '2 days 3 hours', 'kazatu', 'Бас корпус, акт залы', 'published'::event_status),
  ('AgroTech хакатоны', 'Хакатон AgroTech', '48 сағаттық командалық хакатон: ауыл шаруашылығына арналған цифрлық шешімдер.', '48-часовой командный хакатон: цифровые решения для сельского хозяйства.',
   'hackathon', now() + interval '6 days', now() + interval '8 days', 'kazatu', '3-корпус, 210', 'published'::event_status),
  ('Еріктілер сенбілігі', 'Субботник волонтёров', 'Кампусты абаттандыру, кейін шай.', 'Благоустройство кампуса, после — чай.',
   'volunteer', now() + interval '9 days', now() + interval '9 days 2 hours', 'kazatu', 'Жатақхана №2 алды', 'published'::event_status)
) v
where not exists (select 1 from events where title_kk = 'Career Day ҚазАТУ');
