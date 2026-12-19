# MARKET AI — التشغيل والإدارة

## الخدمات
- Backend: FastAPI، نقطة الصحة `GET /health`، وتوثيق OpenAPI في `/docs`.
- Web: Next.js، متغير `NEXT_PUBLIC_API_BASE_URL` يحدد عنوان API. صفحة `/reset-password` تدعم طلب إعادة التعيين وتأكيده.
- Android: مشروع Kotlin/Jetpack Compose في `android/`؛ عنوان API يضبط عبر `API_BASE_URL` في `android/gradle.properties`.

## التشغيل المحلي
1. انسخ `.env.example` إلى `.env` وضع `JWT_SECRET` عشوائياً بطول 32 محرفاً على الأقل.
2. شغّل `docker compose up --build`.
3. شغّل الويب من `web/` عبر `npm install && npm run dev`.
4. افتح API على `http://localhost:8000/health` والويب على `http://localhost:3000`.

## الإدارة
- أضف بريد المسؤول إلى `ADMIN_EMAILS` (قائمة مفصولة بفواصل) ثم سجّل الدخول بهذا الحساب.
- استعادة كلمة المرور تتطلب إعداد `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_FROM_EMAIL`, `SMTP_USE_TLS` و`WEB_BASE_URL`. روابط التعيين صالحة لمدة `PASSWORD_RESET_MINUTES` وتُبطل بعد تغيير كلمة المرور.
- لوحة الإدارة تعتمد على `/v1/admin/overview` و`/v1/admin/users`.
- تعطيل المستخدم متاح عبر `PATCH /v1/admin/users/{id}/status?is_active=false`.
- لا تضع أسراراً في Git أو ملفات `.env.example`.

## التكاملات
- الذكاء الاصطناعي يستخدم واجهة متوافقة مع OpenAI عبر `AI_API_KEY`, `AI_BASE_URL`, `AI_MODEL`.
- OAuth الاجتماعي يحتاج إنشاء تطبيقات رسمية وإضافة Client ID/Key وRedirect URI لكل مزود. لا يتم حفظ/تبادل رموز الوصول في هذه النسخة.
- الدفع غير مفعل. يلزم اختيار مزود متاح قانونياً للبلد، بيانات تاجر، Webhooks موثقة، دفتر أرصدة ذري واختبارات sandbox قبل تحصيل أي مبلغ.

## الصيانة والأمان
- مخطط الإنتاج يُدار عبر Alembic؛ صورة Docker تنفذ `alembic upgrade head` قبل تشغيل API. أضف revision جديداً عند تغيير النماذج.
- إعداد `ADMIN_EMAILS` ضروري؛ لا يوجد حساب مسؤول افتراضي.
- استخدم HTTPS، قيود CORS دقيقة، rate limiting، نسخ احتياطية، مراقبة وتنبيهات.
- اختبر استعادة النسخ الاحتياطية وتدوير الأسرار دورياً.


## النشر على Render
- يحدد `render.yaml` الفرع `market-ai-release` لخدمتي Web وAPI مع النشر التلقائي عند كل commit بعد ربط Blueprint بالمستودع.
- راجع `docs/ENVIRONMENT_VARIABLES.md` لإعداد المتغيرات. لا تضع الأسرار في Git.
- قاعدة البيانات المجانية على Render مؤقتة وليست تخزيناً دائماً؛ يلزم اختيار خطة PostgreSQL مدفوعة أو مزود دائم آخر قبل اعتماد بيانات الإنتاج. لا يتم إنشاء مورد مدفوع دون موافقة صريحة.
