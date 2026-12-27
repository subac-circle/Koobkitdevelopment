-- 0018: accept the content types Android/ktor may send for AAC voice notes, and only let messages
-- reference .m4a (voice) / .jpg (image) files. Size limit (3 MB) and membership policies stay.
update storage.buckets
   set allowed_mime_types = array['image/jpeg','audio/mp4','audio/x-m4a','audio/m4a','audio/mp4a-latm','audio/aac','audio/x-aac','audio/mpeg','application/octet-stream']
 where id = 'chat-media';
alter table public.chat_messages
  add constraint chat_messages_voice_ext_chk check (kind <> 'voice' or media_path ~ '\.m4a$'),
  add constraint chat_messages_image_ext_chk check (kind <> 'image' or media_path ~ '\.jpg$');
