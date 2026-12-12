-- The scheduled cleanup can see and remove only expired outbox rows.
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'staff_outbox_cleanup') THEN
        GRANT SELECT (created_at), DELETE ON public.outbox TO staff_outbox_cleanup;
        CREATE POLICY outbox_cleanup_select ON public.outbox
            FOR SELECT TO staff_outbox_cleanup USING (created_at < now() - interval '7 days');
        CREATE POLICY outbox_cleanup_delete ON public.outbox
            FOR DELETE TO staff_outbox_cleanup USING (created_at < now() - interval '7 days');
    END IF;
END
$$;
