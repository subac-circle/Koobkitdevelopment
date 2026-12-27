alter table public.chat_messages drop constraint if exists chat_messages_voice_ext_chk, drop constraint if exists chat_messages_image_ext_chk;
update storage.buckets set allowed_mime_types = array['image/jpeg','audio/mp4','audio/aac'] where id = 'chat-media';
