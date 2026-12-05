import os
import psycopg
from psycopg.rows import dict_row


def connect():
    return psycopg.connect(os.environ["IDP_DATABASE_URL"], row_factory=dict_row)
