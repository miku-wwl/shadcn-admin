INSERT INTO users(id, first_name, last_name, username, email, phone_number, status, role, demo)
SELECT md5('demo-user-' || n)::uuid, 'Demo Member', lpad(n::text, 3, '0'),
       'demo-member-' || lpad(n::text, 3, '0'), 'demo-' || n || '@example.invalid',
       '+1 555 010 ' || lpad(n::text, 3, '0'),
       CASE WHEN n % 13 = 0 THEN 'suspended' WHEN n % 11 = 0 THEN 'inactive'
            WHEN n % 17 = 0 THEN 'invited' ELSE 'active' END,
       (ARRAY['cashier','manager','admin'])[1 + n % 3], true
FROM generate_series(1, 500) AS n;

SELECT pg_advisory_xact_lock(941802);
INSERT INTO tasks(id, title, status, label, priority, demo)
SELECT 'TASK-' || nextval('task_number'), 'Demo task ' || lpad(n::text, 3, '0') || ': ' ||
       (ARRAY['Review application feedback', 'Write a deployment checklist', 'Triage support items',
              'Verify account settings', 'Improve dashboard accessibility'])[1 + n % 5],
       (ARRAY['backlog','todo','in progress','done','canceled'])[1 + n % 5],
       (ARRAY['bug','feature','documentation'])[1 + n % 3],
       (ARRAY['low','medium','high','critical'])[1 + n % 4], true
FROM generate_series(1, 100) AS n;

WITH people AS (
    SELECT (SELECT id FROM users WHERE role = 'superadmin' AND status = 'active'
            ORDER BY created_at, id LIMIT 1) AS admin,
           md5('demo-user-' || n)::uuid AS contact, n
    FROM generate_series(1, 6) AS n
)
INSERT INTO conversations(id, direct_key, updated_at)
SELECT md5('demo-chat-' || n)::uuid, least(admin::text, contact::text) || ':' || greatest(admin::text, contact::text),
       now() - (n || ' hours')::interval
FROM people;

INSERT INTO conversation_members(conversation_id, user_id)
SELECT md5('demo-chat-' || n)::uuid, md5('demo-user-' || n)::uuid
FROM generate_series(1, 6) AS n
UNION ALL
SELECT c.id, a.id FROM conversations c
CROSS JOIN (SELECT id FROM users WHERE role = 'superadmin' AND status = 'active' ORDER BY created_at, id LIMIT 1) a
WHERE c.id IN (SELECT md5('demo-chat-' || n)::uuid FROM generate_series(1, 6) n);

INSERT INTO messages(conversation_id, sender_id, content, created_at)
SELECT c.id, md5('demo-user-' || n)::uuid, 'Demo conversation about ' ||
    (ARRAY['task progress','monthly reports','onboarding','team updates','account settings','documentation'])[n],
    c.updated_at - interval '10 minutes'
FROM generate_series(1, 6) AS n JOIN conversations c ON c.id = md5('demo-chat-' || n)::uuid;

INSERT INTO messages(conversation_id, sender_id, content, created_at)
SELECT c.id, md5('demo-user-' || n)::uuid, 'This sample message was seeded for the demo.', c.updated_at
FROM generate_series(1, 6) AS n JOIN conversations c ON c.id = md5('demo-chat-' || n)::uuid;

INSERT INTO sales_transactions(id, customer_name, customer_email, amount, sold_at, demo)
SELECT md5('demo-sale-' || month || '-' || item)::uuid, 'Demo Customer ' || item,
       'demo-customer-' || item || '@example.invalid',
       (72 + (12 - month) * 11 + item * 37.50)::numeric(14,2),
       date_trunc('month', current_date) - month * interval '1 month' + interval '9 hours' + item * interval '1 minute',
       true
FROM generate_series(0, 11) AS month CROSS JOIN generate_series(1, 12) AS item;

INSERT INTO subscriptions(id, started_at, demo)
SELECT md5('demo-subscription-' || n)::uuid, current_date - (n % 330), true
FROM generate_series(1, 180) AS n;

INSERT INTO analytics_daily(day, referrer, device, clicks, visitors, sessions, bounces, duration_seconds, demo)
SELECT current_date - day, referrer, device, 25 + (day * 7 + length(referrer) * 3) % 72,
       12 + (day * 3 + length(device) * 4) % 35, 15 + day % 29,
       4 + day % 10, (15 + day % 29) * (90 + day % 32), true
FROM generate_series(0, 364) AS day
CROSS JOIN unnest(ARRAY['Direct','Search','Referral','Email']) AS referrer
CROSS JOIN unnest(ARRAY['Desktop','Mobile','Tablet']) AS device;
