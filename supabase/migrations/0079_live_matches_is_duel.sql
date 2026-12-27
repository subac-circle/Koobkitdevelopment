-- 0079 (Koobkit 1.13.1): live_matches gets the column is_duel (the Live tab lists Quick Match duels in their own section).
create or replace view public.live_matches with (security_invoker = true) as
 SELECT m.id,
    m.tournament_id,
    t.name AS tournament_name,
    t.game,
    m.round,
    m.started_at,
    he.name AS home_name,
    ae.name AS away_name,
    live_mode_of(t.game) AS live_mode,
    m.home_score,
    m.away_score,
    m.sharing,
    he.photo_url AS home_photo,
    ae.photo_url AS away_photo,
    ((m.referee_id = ( SELECT auth.uid() AS uid)) OR ((t.created_by = ( SELECT auth.uid() AS uid)) AND t.organizer_is_referee) OR (EXISTS ( SELECT 1
           FROM tournament_moderators tm
          WHERE ((tm.tournament_id = t.id) AND (tm.user_id = ( SELECT auth.uid() AS uid)))))) AS i_am_referee,
        CASE
            WHEN (EXISTS ( SELECT 1
               FROM (tournament_participants tp
                 LEFT JOIN sport_teams st ON ((st.id = tp.team_id)))
              WHERE ((tp.id = m.home_participant_id) AND ((tp.user_id = ( SELECT auth.uid() AS uid)) OR (st.owner_id = ( SELECT auth.uid() AS uid)))))) THEN 'home'::text
            WHEN (EXISTS ( SELECT 1
               FROM (tournament_participants tp
                 LEFT JOIN sport_teams st ON ((st.id = tp.team_id)))
              WHERE ((tp.id = m.away_participant_id) AND ((tp.user_id = ( SELECT auth.uid() AS uid)) OR (st.owner_id = ( SELECT auth.uid() AS uid)))))) THEN 'away'::text
            ELSE NULL::text
        END AS my_side,
    t.is_duel
   FROM (((matches m
     JOIN tournaments t ON ((t.id = m.tournament_id)))
     LEFT JOIN tournament_entries he ON ((he.id = m.home_participant_id)))
     LEFT JOIN tournament_entries ae ON ((ae.id = m.away_participant_id)))
  WHERE ((m.status = 'live'::text) AND (m.is_bye = false) AND (m.sharing OR is_staff() OR can_run_tournament(t.id) OR (EXISTS ( SELECT 1
           FROM my_matches mm
          WHERE (mm.id = m.id)))));
