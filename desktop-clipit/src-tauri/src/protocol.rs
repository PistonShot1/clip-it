use serde::{Deserialize, Serialize};

pub const PROTOCOL_VERSION: u32 = 1;
pub const PORT: u16 = 47823;
pub const SERVICE_TYPE: &str = "_clipit._tcp.local.";

#[derive(Serialize, Deserialize, Debug, Clone)]
#[serde(tag = "type", rename_all = "snake_case")]
pub enum Msg {
    Hello {
        v: u32,
        id: String,
        name: String,
        platform: String,
        #[serde(rename = "pub")]
        pub_key: String,
    },
    PairAccept,
    PairReject,
    Clip {
        nonce: String,
        ct: String,
    },
}

#[derive(Serialize, Deserialize, Debug, Clone)]
pub struct ClipPayload {
    pub id: String,
    pub text: String,
    pub ts: i64,
}
