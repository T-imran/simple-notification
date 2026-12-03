CREATE TABLE email_template (
    id         SERIAL PRIMARY KEY,
    type       VARCHAR(50)  NOT NULL UNIQUE,
    name       VARCHAR(100) NOT NULL,
    subject    VARCHAR(998) NOT NULL,
    body_html  TEXT         NOT NULL,
    variables  TEXT[]       NOT NULL DEFAULT '{}',
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

INSERT INTO email_template (type, name, subject, body_html, variables) VALUES
(
    'OTP',
    'One-Time Password',
    'Your OTP Code - {{app_name}}',
    '<!DOCTYPE html><html><body><div style="font-family:Arial,sans-serif;max-width:600px;margin:auto;padding:24px"><div style="text-align:center;margin-bottom:24px"><h1 style="color:#2563eb;margin:0">{{app_name}}</h1></div><p>Hello <strong>{{user_name}}</strong>,</p><p>Your one-time password is:</p><div style="background:#eff6ff;border:2px solid #bfdbfe;border-radius:12px;padding:28px;text-align:center;margin:24px 0"><span style="font-size:40px;letter-spacing:10px;font-weight:bold;color:#1d4ed8">{{otp_value}}</span></div><p style="font-size:14px;color:#374151">This OTP expires in <strong>{{expiry_minutes}} minutes</strong>. Do not share it with anyone.</p><hr style="border:none;border-top:1px solid #e5e7eb;margin:24px 0"><p style="font-size:12px;color:#9ca3af;text-align:center">If you did not request this, please ignore this email.</p></div></body></html>',
    ARRAY['otp_value','expiry_minutes','app_name','user_name']
),
(
    'TEMP_PASS',
    'Temporary Password',
    'Your Temporary Password - {{app_name}}',
    '<!DOCTYPE html><html><body><div style="font-family:Arial,sans-serif;max-width:600px;margin:auto;padding:24px"><div style="text-align:center;margin-bottom:24px"><h1 style="color:#16a34a;margin:0">{{app_name}}</h1></div><p>Hello <strong>{{username}}</strong>,</p><p>A temporary password has been created for your account:</p><div style="background:#f0fdf4;border:2px solid #bbf7d0;border-radius:12px;padding:28px;text-align:center;margin:24px 0"><span style="font-size:28px;font-weight:bold;color:#15803d;letter-spacing:4px">{{temp_password}}</span></div><p style="font-size:14px;color:#374151"><strong>Please log in and change your password immediately.</strong></p><hr style="border:none;border-top:1px solid #e5e7eb;margin:24px 0"><p style="font-size:12px;color:#9ca3af;text-align:center">If you did not request this, contact support immediately.</p></div></body></html>',
    ARRAY['temp_password','username','app_name']
);
