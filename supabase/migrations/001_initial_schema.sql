-- ============================================================================
-- hey Dude — Migration 001: Normalized PostgreSQL Schema (26 tables)
-- Run in Supabase SQL Editor (Dashboard -> SQL Editor) or via Supabase CLI.
-- ============================================================================

create extension if not exists "pgcrypto";

-- 1. profiles (publicly permitted fields; phone_number kept strictly guarded by RLS/RPC)
create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    phone_e164 text unique,
    phone_hash text unique, -- SHA-256 hex of normalized E.164 for privacy-preserving contact discovery
    full_name text not null check (char_length(full_name) between 1 and 80),
    username text unique not null check (username ~ '^[a-z0-9_.]{3,30}$'),
    about text not null default 'Hey Dude! I am using hey Dude.' check (char_length(about) <= 180),
    avatar_path text,
    is_verified boolean not null default false,
    profile_completed boolean not null default false,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

-- 2. user_devices (session & push token management)
create table if not exists public.user_devices (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    device_name text not null,
    platform text not null check (platform in ('android', 'ios', 'web')),
    fcm_token text,
    app_version text,
    last_active_at timestamptz not null default now(),
    revoked_at timestamptz,
    created_at timestamptz not null default now()
);

-- 3. contacts (user-consented contact list)
create table if not exists public.contacts (
    id uuid primary key default gen_random_uuid(),
    owner_id uuid not null references public.profiles(id) on delete cascade,
    contact_user_id uuid not null references public.profiles(id) on delete cascade,
    display_alias text check (char_length(display_alias) <= 80),
    created_at timestamptz not null default now(),
    unique (owner_id, contact_user_id),
    check (owner_id <> contact_user_id)
);

-- 4. conversations (direct, group, community, announcement)
create table if not exists public.conversations (
    id uuid primary key default gen_random_uuid(),
    type text not null check (type in ('direct', 'group', 'community')),
    direct_key text unique, -- canonical sorted 'uuid1:uuid2' for direct chats
    title text check (char_length(title) <= 60),
    description text check (char_length(description) <= 500),
    avatar_path text,
    created_by uuid references public.profiles(id) on delete set null,
    only_admins_can_send boolean not null default false,
    only_admins_can_edit boolean not null default true,
    last_message_at timestamptz not null default now(),
    last_message_preview text,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

-- 5. conversation_members
create table if not exists public.conversation_members (
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    role text not null default 'member' check (role in ('owner', 'admin', 'member')),
    muted_until timestamptz,
    is_archived boolean not null default false,
    is_pinned boolean not null default false,
    unread_count integer not null default 0 check (unread_count >= 0),
    last_read_message_id uuid,
    cleared_at timestamptz,
    joined_at timestamptz not null default now(),
    primary key (conversation_id, user_id)
);

-- 6. messages
create table if not exists public.messages (
    id uuid primary key default gen_random_uuid(),
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    sender_id uuid not null references public.profiles(id) on delete cascade,
    type text not null default 'text' check (
        type in ('text', 'image', 'video', 'audio', 'voice', 'document', 'location', 'contact', 'gif', 'system')
    ),
    body text,
    ciphertext text, -- Reserved for client-side E2EE payloads
    encryption_header jsonb,
    reply_to_id uuid references public.messages(id) on delete set null,
    forwarded_from_id uuid references public.messages(id) on delete set null,
    metadata jsonb not null default '{}'::jsonb, -- lat/lng, contact card, waveform, duration_ms
    edited_at timestamptz,
    deleted_for_everyone boolean not null default false,
    deleted_for_users uuid[] not null default '{}'::uuid[],
    created_at timestamptz not null default now()
);

-- 7. message_receipts
create table if not exists public.message_receipts (
    message_id uuid not null references public.messages(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    status text not null check (status in ('delivered', 'read')),
    updated_at timestamptz not null default now(),
    primary key (message_id, user_id)
);

-- 8. message_reactions
create table if not exists public.message_reactions (
    message_id uuid not null references public.messages(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    emoji text not null check (char_length(emoji) between 1 and 16),
    created_at timestamptz not null default now(),
    primary key (message_id, user_id)
);

-- 9. attachments
create table if not exists public.attachments (
    id uuid primary key default gen_random_uuid(),
    message_id uuid not null references public.messages(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    uploader_id uuid not null references public.profiles(id) on delete cascade,
    bucket text not null check (bucket in ('chat-media', 'voice-messages', 'documents')),
    storage_path text not null,
    file_name text,
    mime_type text not null,
    size_bytes bigint not null check (size_bytes > 0 and size_bytes <= 104857600),
    width integer,
    height integer,
    duration_ms integer,
    waveform jsonb,
    created_at timestamptz not null default now()
);

-- 10. user_presence
create table if not exists public.user_presence (
    user_id uuid primary key references public.profiles(id) on delete cascade,
    is_online boolean not null default false,
    last_seen_at timestamptz not null default now()
);

-- 11. typing_indicators
create table if not exists public.typing_indicators (
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    is_typing boolean not null default false,
    updated_at timestamptz not null default now(),
    primary key (conversation_id, user_id)
);

-- 12. user_blocks
create table if not exists public.user_blocks (
    blocker_id uuid not null references public.profiles(id) on delete cascade,
    blocked_id uuid not null references public.profiles(id) on delete cascade,
    reason text,
    created_at timestamptz not null default now(),
    primary key (blocker_id, blocked_id),
    check (blocker_id <> blocked_id)
);

-- 13. user_reports
create table if not exists public.user_reports (
    id uuid primary key default gen_random_uuid(),
    reporter_id uuid not null references public.profiles(id) on delete cascade,
    reported_user_id uuid references public.profiles(id) on delete set null,
    reported_message_id uuid references public.messages(id) on delete set null,
    category text not null check (category in ('spam', 'harassment', 'scam', 'illegal', 'other')),
    details text check (char_length(details) <= 1000),
    status text not null default 'open' check (status in ('open', 'reviewing', 'resolved')),
    created_at timestamptz not null default now()
);

-- 14. statuses (24-hour expiring stories)
create table if not exists public.statuses (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    type text not null check (type in ('text', 'image', 'video')),
    caption text check (char_length(caption) <= 700),
    background_hex text default '#1769E8',
    media_path text,
    mime_type text,
    privacy text not null default 'contacts' check (privacy in ('everyone', 'contacts', 'contacts_except', 'only_selected')),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    created_at timestamptz not null default now()
);

-- 15. status_views
create table if not exists public.status_views (
    status_id uuid not null references public.statuses(id) on delete cascade,
    viewer_id uuid not null references public.profiles(id) on delete cascade,
    reaction text,
    viewed_at timestamptz not null default now(),
    primary key (status_id, viewer_id)
);

-- 16. status_privacy
create table if not exists public.status_privacy (
    owner_id uuid not null references public.profiles(id) on delete cascade,
    target_user_id uuid not null references public.profiles(id) on delete cascade,
    rule text not null check (rule in ('allow', 'exclude')),
    created_at timestamptz not null default now(),
    primary key (owner_id, target_user_id)
);

-- 17. calls
create table if not exists public.calls (
    id uuid primary key default gen_random_uuid(),
    conversation_id uuid references public.conversations(id) on delete set null,
    caller_id uuid not null references public.profiles(id) on delete cascade,
    call_type text not null check (call_type in ('voice', 'video')),
    status text not null default 'ringing' check (
        status in ('ringing', 'accepted', 'rejected', 'missed', 'ended', 'failed')
    ),
    started_at timestamptz not null default now(),
    answered_at timestamptz,
    ended_at timestamptz,
    duration_seconds integer not null default 0
);

-- 18. call_participants
create table if not exists public.call_participants (
    call_id uuid not null references public.calls(id) on delete cascade,
    user_id uuid not null references public.profiles(id) on delete cascade,
    state text not null default 'invited' check (state in ('invited', 'ringing', 'joined', 'declined', 'left')),
    joined_at timestamptz,
    left_at timestamptz,
    primary key (call_id, user_id)
);

-- 19. call_signals (WebRTC SDP offer/answer & ICE candidate exchange)
create table if not exists public.call_signals (
    id uuid primary key default gen_random_uuid(),
    call_id uuid not null references public.calls(id) on delete cascade,
    sender_id uuid not null references public.profiles(id) on delete cascade,
    recipient_id uuid not null references public.profiles(id) on delete cascade,
    signal_type text not null check (signal_type in ('offer', 'answer', 'ice', 'hangup', 'mute', 'video_toggle')),
    payload jsonb not null,
    created_at timestamptz not null default now()
);

-- 20. user_settings
create table if not exists public.user_settings (
    user_id uuid primary key references public.profiles(id) on delete cascade,
    theme_mode text not null default 'blue' check (theme_mode in ('light', 'dark', 'blue', 'purple', 'green')),
    font_size text not null default 'medium' check (font_size in ('small', 'medium', 'large')),
    chat_wallpaper text not null default 'default',
    last_seen_visibility text not null default 'everyone' check (last_seen_visibility in ('everyone', 'contacts', 'nobody')),
    online_visibility text not null default 'everyone' check (online_visibility in ('everyone', 'same_as_last_seen')),
    photo_visibility text not null default 'everyone' check (photo_visibility in ('everyone', 'contacts', 'nobody')),
    about_visibility text not null default 'everyone' check (about_visibility in ('everyone', 'contacts', 'nobody')),
    read_receipts_enabled boolean not null default true,
    enter_to_send boolean not null default false,
    media_auto_download text not null default 'wifi' check (media_auto_download in ('always', 'wifi', 'never')),
    notifications_enabled boolean not null default true,
    notification_sound boolean not null default true,
    notification_vibrate boolean not null default true,
    notification_preview boolean not null default true,
    updated_at timestamptz not null default now()
);

-- 21. notifications
create table if not exists public.notifications (
    id uuid primary key default gen_random_uuid(),
    recipient_id uuid not null references public.profiles(id) on delete cascade,
    category text not null check (category in ('message', 'group', 'call', 'status', 'invite', 'system')),
    title text not null,
    body text not null,
    data jsonb not null default '{}'::jsonb,
    read_at timestamptz,
    created_at timestamptz not null default now()
);

-- 22. starred_messages
create table if not exists public.starred_messages (
    user_id uuid not null references public.profiles(id) on delete cascade,
    message_id uuid not null references public.messages(id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (user_id, message_id)
);

-- 23. message_pins
create table if not exists public.message_pins (
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null references public.messages(id) on delete cascade,
    pinned_by uuid references public.profiles(id) on delete set null,
    expires_at timestamptz,
    pinned_at timestamptz not null default now(),
    primary key (conversation_id, message_id)
);

-- 24. group_invites
create table if not exists public.group_invites (
    id uuid primary key default gen_random_uuid(),
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    token text unique not null default encode(gen_random_bytes(16), 'hex'),
    created_by uuid references public.profiles(id) on delete set null,
    requires_approval boolean not null default false,
    expires_at timestamptz,
    revoked_at timestamptz,
    created_at timestamptz not null default now()
);

-- 25. encryption_devices (PUBLIC keys only — private keys NEVER leave Android Keystore!)
create table if not exists public.encryption_devices (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references public.profiles(id) on delete cascade,
    device_id uuid not null references public.user_devices(id) on delete cascade,
    identity_public_key text not null,
    signed_prekey_public text not null,
    signed_prekey_signature text not null,
    registration_id integer not null,
    created_at timestamptz not null default now(),
    unique (user_id, device_id)
);

-- 26. encryption_prekeys (one-time public prekeys)
create table if not exists public.encryption_prekeys (
    id uuid primary key default gen_random_uuid(),
    encryption_device_id uuid not null references public.encryption_devices(id) on delete cascade,
    key_id integer not null,
    public_key text not null,
    consumed_at timestamptz,
    created_at timestamptz not null default now(),
    unique (encryption_device_id, key_id)
);

-- Performance indexes
create index if not exists idx_messages_conversation_created on public.messages(conversation_id, created_at desc);
create index if not exists idx_messages_sender on public.messages(sender_id);
create index if not exists idx_members_user on public.conversation_members(user_id);
create index if not exists idx_statuses_expires on public.statuses(expires_at);
create index if not exists idx_statuses_user on public.statuses(user_id, created_at desc);
create index if not exists idx_calls_started on public.calls(started_at desc);
create index if not exists idx_call_signals_call on public.call_signals(call_id, created_at asc);
create index if not exists idx_notifications_recipient on public.notifications(recipient_id, created_at desc);
create index if not exists idx_profiles_phone_hash on public.profiles(phone_hash);

-- Enable Supabase Realtime publications for live updates
alter publication supabase_realtime add table public.messages;
alter publication supabase_realtime add table public.conversation_members;
alter publication supabase_realtime add table public.conversations;
alter publication supabase_realtime add table public.message_reactions;
alter publication supabase_realtime add table public.message_receipts;
alter publication supabase_realtime add table public.typing_indicators;
alter publication supabase_realtime add table public.user_presence;
alter publication supabase_realtime add table public.statuses;
alter publication supabase_realtime add table public.calls;
alter publication supabase_realtime add table public.call_signals;
