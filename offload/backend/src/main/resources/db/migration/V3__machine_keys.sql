-- V3: a machine proves who it is with its own key (decision 49). Only the SHA-256 of the key is
-- stored, so a copy of the database does not let anybody act as a machine.
ALTER TABLE machine
    ADD COLUMN key_hash text UNIQUE CHECK (key_hash ~ '^[0-9a-f]{64}$'),
    ADD COLUMN key_created_by text,
    ADD FOREIGN KEY (ws,key_created_by) REFERENCES member,
    ADD CHECK ((key_hash IS NULL) = (key_created_by IS NULL));
