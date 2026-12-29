-- ============================================================================
-- hey Dude — Migration 003: Zero-Trust Row Level Security (RLS) Policies
-- RLS is enabled on EVERY exposed user-data table.
-- ============================================================================

alter table public.profiles enable row level security;
alter table public.user_devices enable row level security;
alter table public.contacts enable row level security;
alter table public.conversations enable row level security;
alter table public.conversation_members enable row level security;
alter table public.messages enable row level security;
alter table public.message_receipts enable row level security;
alter table public.message_reactions enable row level security;
alter table public.attachments enable row level security;
alter table public.user_presence enable row level security;
alter table public.typing_indicators enable row level security;
alter table public.user_blocks enable row level security;
alter table public.user_reports enable row level security;
alter table public.statuses enable row level security;
alter table public.status_views enable row level security;
alter table public.status_privacy enable row level security;
alter table public.calls enable row level security;
alter table public.call_participants enable row level security;
alter table public.call_signals enable row level security;
alter table public.user_settings enable row level security;
alter table public.notifications enable row level security;
alter table public.starred_messages enable row level security;
alter table public.message_pins enable row level security;
alter table public.group_invites enable row level security;
alter table public.encryption_devices enable row level security;
alter table public.encryption_prekeys enable row level security;

-- PROFILES: Authenticated users can view basic profile info (phone_e164 guarded by column view/client policy).
-- Only owner can insert/update their own profile.
create policy profiles_select_auth on public.profiles
    for select using (auth.uid() is not null);
create policy profiles_insert_own on public.profiles
    for insert with check (auth.uid() = id);
create policy profiles_update_own on public.profiles
    for update using (auth.uid() = id) with check (auth.uid() = id);

-- Note: For production strict column secrecy, query public_profiles view for other users:
create or replace view public.public_profiles as
    select id, full_name, username, about, avatar_path, is_verified, profile_completed, created_at
    from public.profiles;
grant select on public.public_profiles to authenticated;

-- USER_DEVICES: Owner only
create policy user_devices_own on public.user_devices
    for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

-- CONTACTS: Owner only
create policy contacts_own on public.contacts
    for all using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

-- CONVERSATIONS: Members only (updates by admins for groups)
create policy conversations_select_member on public.conversations
    for select using (public.is_conversation_member(id));
create policy conversations_update_admin on public.conversations
    for update using (public.is_conversation_admin(id));
create policy conversations_insert_auth on public.conversations
    for insert with check (auth.uid() = created_by);

-- CONVERSATION_MEMBERS: Members can view peers; users can update own mute/archive/pin/read; admins manage membership
create policy cm_select_member on public.conversation_members
    for select using (public.is_conversation_member(conversation_id));
create policy cm_insert_admin on public.conversation_members
    for insert with check (
        public.is_conversation_admin(conversation_id)
        or (auth.uid() = user_id and exists (
            select 1 from public.conversations c
            where c.id = conversation_id and c.created_by = auth.uid()
        ))
    );
create policy cm_update_self_or_admin on public.conversation_members
    for update using (auth.uid() = user_id or public.is_conversation_admin(conversation_id));
create policy cm_delete_self_or_admin on public.conversation_members
    for delete using (auth.uid() = user_id or public.is_conversation_admin(conversation_id));

-- MESSAGES: Conversation members only; sender must be auth.uid()
create policy messages_select_member on public.messages
    for select using (public.is_conversation_member(conversation_id));
create policy messages_insert_sender on public.messages
    for insert with check (
        auth.uid() = sender_id
        and public.is_conversation_member(conversation_id)
        and (
            not exists (
                select 1 from public.conversations c
                where c.id = conversation_id and c.only_admins_can_send = true
            )
            or public.is_conversation_admin(conversation_id)
        )
    );
create policy messages_update_own_or_delete_for_me on public.messages
    for update using (public.is_conversation_member(conversation_id))
    with check (auth.uid() = sender_id or public.is_conversation_member(conversation_id));

-- MESSAGE_RECEIPTS: Members can read; users write own receipt
create policy receipts_select on public.message_receipts
    for select using (exists (
        select 1 from public.messages m
        where m.id = message_id and public.is_conversation_member(m.conversation_id)
    ));
create policy receipts_write_own on public.message_receipts
    for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

-- MESSAGE_REACTIONS: Members read; users write own
create policy reactions_select on public.message_reactions
    for select using (exists (
        select 1 from public.messages m
        where m.id = message_id and public.is_conversation_member(m.conversation_id)
    ));
create policy reactions_write_own on public.message_reactions
    for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

-- ATTACHMENTS: Conversation members only
create policy attachments_select_member on public.attachments
    for select using (public.is_conversation_member(conversation_id));
create policy attachments_insert_uploader on public.attachments
    for insert with check (auth.uid() = uploader_id and public.is_conversation_member(conversation_id));

-- USER_PRESENCE
create policy presence_select_auth on public.user_presence
    for select using (auth.uid() is not null);
create policy presence_write_own on public.user_presence
    for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

-- TYPING_INDICATORS
create policy typing_select_member on public.typing_indicators
    for select using (public.is_conversation_member(conversation_id));
create policy typing_write_own on public.typing_indicators
    for all using (auth.uid() = user_id and public.is_conversation_member(conversation_id))
    with check (auth.uid() = user_id and public.is_conversation_member(conversation_id));

-- USER_BLOCKS & USER_REPORTS
create policy blocks_own on public.user_blocks
    for all using (auth.uid() = blocker_id) with check (auth.uid() = blocker_id);
create policy reports_insert_own on public.user_reports
    for insert with check (auth.uid() = reporter_id);
create policy reports_select_own on public.user_reports
    for select using (auth.uid() = reporter_id);

-- STATUSES: Respect expiration and privacy rules
create policy statuses_select_visible on public.statuses
    for select using (
        auth.uid() is not null
        and (
            user_id = auth.uid()
            or (
                expires_at > now()
                and not public.is_blocked_between(auth.uid(), user_id)
                and (
                    privacy = 'everyone'
                    or (privacy = 'contacts' and exists (
                        select 1 from public.contacts c
                        where c.owner_id = statuses.user_id and c.contact_user_id = auth.uid()
                    ))
                    or (privacy = 'contacts_except' and not exists (
                        select 1 from public.status_privacy sp
                        where sp.owner_id = statuses.user_id
                          and sp.target_user_id = auth.uid()
                          and sp.rule = 'exclude'
                    ))
                    or (privacy = 'only_selected' and exists (
                        select 1 from public.status_privacy sp
                        where sp.owner_id = statuses.user_id
                          and sp.target_user_id = auth.uid()
                          and sp.rule = 'allow'
                    ))
                )
            )
        )
    );
create policy statuses_write_own on public.statuses
    for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

-- STATUS_VIEWS
create policy status_views_select on public.status_views
    for select using (
        auth.uid() = viewer_id
        or exists (select 1 from public.statuses s where s.id = status_id and s.user_id = auth.uid())
    );
create policy status_views_insert on public.status_views
    for insert with check (auth.uid() = viewer_id);

-- STATUS_PRIVACY
create policy status_privacy_own on public.status_privacy
    for all using (auth.uid() = owner_id) with check (auth.uid() = owner_id);

-- CALLS, PARTICIPANTS, SIGNALS
create policy calls_select_participant on public.calls
    for select using (
        caller_id = auth.uid()
        or exists (select 1 from public.call_participants cp where cp.call_id = id and cp.user_id = auth.uid())
    );
create policy calls_insert_caller on public.calls
    for insert with check (auth.uid() = caller_id);
create policy calls_update_participant on public.calls
    for update using (
        caller_id = auth.uid()
        or exists (select 1 from public.call_participants cp where cp.call_id = id and cp.user_id = auth.uid())
    );

create policy call_participants_select on public.call_participants
    for select using (exists (
        select 1 from public.calls c
        where c.id = call_id and (c.caller_id = auth.uid() or user_id = auth.uid())
    ));
create policy call_participants_write on public.call_participants
    for all using (
        user_id = auth.uid()
        or exists (select 1 from public.calls c where c.id = call_id and c.caller_id = auth.uid())
    )
    with check (
        user_id = auth.uid()
        or exists (select 1 from public.calls c where c.id = call_id and c.caller_id = auth.uid())
    );

create policy call_signals_select on public.call_signals
    for select using (sender_id = auth.uid() or recipient_id = auth.uid());
create policy call_signals_insert on public.call_signals
    for insert with check (
        sender_id = auth.uid()
        and exists (
            select 1 from public.call_participants cp
            where cp.call_id = call_signals.call_id and cp.user_id = auth.uid()
        )
    );

-- USER_SETTINGS, NOTIFICATIONS, STARRED_MESSAGES
create policy user_settings_own on public.user_settings
    for all using (auth.uid() = user_id) with check (auth.uid() = user_id);
create policy notifications_own on public.notifications
    for select using (auth.uid() = recipient_id);
create policy notifications_update_own on public.notifications
    for update using (auth.uid() = recipient_id);
create policy starred_own on public.starred_messages
    for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

-- MESSAGE_PINS
create policy pins_select_member on public.message_pins
    for select using (public.is_conversation_member(conversation_id));
create policy pins_write_member on public.message_pins
    for all using (public.is_conversation_member(conversation_id))
    with check (public.is_conversation_member(conversation_id));

-- GROUP_INVITES
create policy invites_select_member on public.group_invites
    for select using (public.is_conversation_member(conversation_id));
create policy invites_manage_admin on public.group_invites
    for all using (public.is_conversation_admin(conversation_id))
    with check (public.is_conversation_admin(conversation_id));

-- ENCRYPTION_DEVICES & PREKEYS (public keys readable by authenticated peers, writable only by owner)
create policy enc_devices_select on public.encryption_devices
    for select using (auth.uid() is not null);
create policy enc_devices_write_own on public.encryption_devices
    for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

create policy enc_prekeys_select on public.encryption_prekeys
    for select using (auth.uid() is not null);
create policy enc_prekeys_write_own on public.encryption_prekeys
    for all using (exists (
        select 1 from public.encryption_devices d
        where d.id = encryption_device_id and d.user_id = auth.uid()
    ))
    with check (exists (
        select 1 from public.encryption_devices d
        where d.id = encryption_device_id and d.user_id = auth.uid()
    ));
