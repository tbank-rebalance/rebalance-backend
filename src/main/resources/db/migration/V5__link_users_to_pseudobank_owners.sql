CREATE TABLE pseudobank_owner_link (
    user_id INT PRIMARY KEY REFERENCES "user"(user_id) ON DELETE CASCADE,
    owner_id VARCHAR(255) NOT NULL UNIQUE CHECK (owner_id ~ '^[A-Za-z0-9_-]+$')
);
