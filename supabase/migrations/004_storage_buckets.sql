-- ============================================================================
-- hey Dude — Migration 004: Private Storage Buckets & Storage RLS Policies
-- All buckets are PRIVATE — downloads always use authenticated signed URLs.
-- ============================================================================

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values
    ('avatars', 'avatars', false, 5242880, array['image/jpeg', 'image/png', 'image/webp']),
    ('chat-media', 'chat-media', false, 52428800, array['image/jpeg', 'image/png', 'image/webp', 'image/gif', 'video/mp4', 'video/quicktime']),
    ('voice-messages', 'voice-messages', false, 20971520, array['audio/mp4', 'audio/aac', 'audio/mpeg', 'audio/ogg', 'audio/wav', 'audio/m4a']),
    ('documents', 'documents', false, 52428800, array['application/pdf', 'application/msword', 'application/vnd.openxmlformats-officedocument.wordprocessingml.document', 'text/plain']),
    ('status-media', 'status-media', false, 31457280, array['image/jpeg', 'image/png', 'image/webp', 'video/mp4'])
on conflict (id) do nothing;

-- Avatars: owners write to {uid}/*; authenticated users can download
create policy avatars_upload_own on storage.objects
    for insert to authenticated
    with check (bucket_id = 'avatars' and (storage.foldername(name))[1] = auth.uid()::text);
create policy avatars_update_own on storage.objects
    for update to authenticated
    using (bucket_id = 'avatars' and (storage.foldername(name))[1] = auth.uid()::text);
create policy avatars_read_auth on storage.objects
    for select to authenticated
    using (bucket_id = 'avatars');

-- Chat media, voice messages, documents: path format is {conversation_id}/{filename}
create policy chat_files_upload_member on storage.objects
    for insert to authenticated
    with check (
        bucket_id in ('chat-media', 'voice-messages', 'documents')
        and public.is_conversation_member(((storage.foldername(name))[1])::uuid)
    );
create policy chat_files_read_member on storage.objects
    for select to authenticated
    using (
        bucket_id in ('chat-media', 'voice-messages', 'documents')
        and public.is_conversation_member(((storage.foldername(name))[1])::uuid)
    );

-- Status media: path format is {owner_uid}/{filename}
create policy status_media_upload_own on storage.objects
    for insert to authenticated
    with check (bucket_id = 'status-media' and (storage.foldername(name))[1] = auth.uid()::text);
create policy status_media_read_auth on storage.objects
    for select to authenticated
    using (bucket_id = 'status-media');
create policy status_media_delete_own on storage.objects
    for delete to authenticated
    using (bucket_id = 'status-media' and (storage.foldername(name))[1] = auth.uid()::text);
