-- ============================================================================
-- hey Dude — Migration 002: Helper Functions, Triggers & Atomic RPCs
-- ============================================================================

-- Safe helper functions to evaluate membership without RLS recursion
create or replace function public.is_conversation_member(conv_id uuid, uid uuid default auth.uid())
returns boolean
language sql
security definer
stable
set search_path = public
as $$
    select exists (
        select 1 from public.conversation_members cm
        where cm.conversation_id = conv_id and cm.user_id = uid
    );
$$;

create or replace function public.is_conversation_admin(conv_id uuid, uid uuid default auth.uid())
returns boolean
language sql
security definer
stable
set search_path = public
as $$
    select exists (
        select 1 from public.conversation_members cm
        where cm.conversation_id = conv_id
          and cm.user_id = uid
          and cm.role in ('owner', 'admin')
    );
$$;

create or replace function public.is_blocked_between(a uuid, b uuid)
returns boolean
language sql
security definer
stable
set search_path = public
as $$
    select exists (
        select 1 from public.user_blocks ub
        where (ub.blocker_id = a and ub.blocked_id = b)
           or (ub.blocker_id = b and ub.blocked_id = a)
    );
$$;

-- Trigger: maintain updated_at
create or replace function public.set_updated_at()
returns trigger
language plpgsql
as $$
begin
    new.updated_at = now();
    return new;
end;
$$;

drop trigger if exists trg_profiles_updated_at on public.profiles;
create trigger trg_profiles_updated_at before update on public.profiles
for each row execute function public.set_updated_at();

drop trigger if exists trg_conversations_updated_at on public.conversations;
create trigger trg_conversations_updated_at before update on public.conversations
for each row execute function public.set_updated_at();

-- Trigger: update conversation last_message metadata and increment unread counts
create or replace function public.on_new_message()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
    update public.conversations
       set last_message_at = new.created_at,
           last_message_preview = case
               when new.deleted_for_everyone then 'Message deleted'
               when new.type = 'text' then left(coalesce(new.body, ''), 120)
               when new.type = 'image' then 'Photo'
               when new.type = 'video' then 'Video'
               when new.type = 'voice' then 'Voice message'
               when new.type = 'audio' then 'Audio'
               when new.type = 'document' then 'Document'
               when new.type = 'location' then 'Location'
               when new.type = 'contact' then 'Contact card'
               else 'Message'
           end
     where id = new.conversation_id;

    update public.conversation_members
       set unread_count = unread_count + 1
     where conversation_id = new.conversation_id
       and user_id <> new.sender_id;

    return new;
end;
$$;

drop trigger if exists trg_on_new_message on public.messages;
create trigger trg_on_new_message after insert on public.messages
for each row execute function public.on_new_message();

-- Atomic RPC: Get or create a direct 1:1 conversation safely
create or replace function public.get_or_create_direct_conversation(target_user_id uuid)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    me uuid := auth.uid();
    dk text;
    conv_id uuid;
begin
    if me is null then
        raise exception 'Authentication required';
    end if;
    if target_user_id = me then
        raise exception 'Cannot message yourself';
    end if;
    if public.is_blocked_between(me, target_user_id) then
        raise exception 'Conversation unavailable';
    end if;

    dk := least(me::text, target_user_id::text) || ':' || greatest(me::text, target_user_id::text);

    select id into conv_id from public.conversations where direct_key = dk;
    if conv_id is not null then
        return conv_id;
    end if;

    insert into public.conversations (type, direct_key, created_by)
    values ('direct', dk, me)
    on conflict (direct_key) do update set updated_at = now()
    returning id into conv_id;

    insert into public.conversation_members (conversation_id, user_id, role)
    values (conv_id, me, 'member'), (conv_id, target_user_id, 'member')
    on conflict do nothing;

    return conv_id;
end;
$$;

-- Atomic RPC: Create a group conversation with validated members
create or replace function public.create_group_conversation(
    p_title text,
    p_description text default null,
    p_member_ids uuid[] default '{}'
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    me uuid := auth.uid();
    conv_id uuid;
    mid uuid;
begin
    if me is null then
        raise exception 'Authentication required';
    end if;
    if char_length(trim(coalesce(p_title, ''))) < 1 or char_length(p_title) > 60 then
        raise exception 'Invalid group title';
    end if;

    insert into public.conversations (type, title, description, created_by)
    values ('group', trim(p_title), p_description, me)
    returning id into conv_id;

    insert into public.conversation_members (conversation_id, user_id, role)
    values (conv_id, me, 'owner');

    foreach mid in array p_member_ids loop
        if mid <> me and not public.is_blocked_between(me, mid) then
            insert into public.conversation_members (conversation_id, user_id, role)
            values (conv_id, mid, 'member')
            on conflict do nothing;
        end if;
    end loop;

    insert into public.messages (conversation_id, sender_id, type, body)
    values (conv_id, me, 'system', 'created group "' || trim(p_title) || '"');

    return conv_id;
end;
$$;

-- Privacy-preserving RPC: discover registered hey Dude users by SHA-256 phone hashes
create or replace function public.discover_contacts_by_hash(p_hashes text[])
returns table (
    id uuid,
    full_name text,
    username text,
    about text,
    avatar_path text,
    phone_hash text
)
language sql
security definer
stable
set search_path = public
as $$
    select p.id, p.full_name, p.username, p.about, p.avatar_path, p.phone_hash
    from public.profiles p
    where auth.uid() is not null
      and p.id <> auth.uid()
      and p.phone_hash = any(p_hashes)
      and not public.is_blocked_between(auth.uid(), p.id);
$$;

-- Cleanup function for expired 24-hour statuses (schedule via pg_cron or Edge Function)
create or replace function public.cleanup_expired_statuses()
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
    deleted_count integer;
begin
    delete from public.statuses where expires_at < now();
    get diagnostics deleted_count = row_count;
    return deleted_count;
end;
$$;
