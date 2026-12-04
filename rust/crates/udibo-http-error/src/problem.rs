use serde::ser::{Serialize, SerializeMap, Serializer};
use serde_json::{Map, Value};

/// The members of an RFC 9457 problem details object, as an [`HttpError`]
/// sends them.
///
/// It serializes to the JSON body: `type` and `instance` only when set, then
/// `status`, `title`, `detail` and every extension member except one named
/// like a standard member.
///
/// [`HttpError`]: crate::HttpError
#[derive(Clone, Debug, PartialEq)]
pub struct ProblemDetails {
    /// `type`: a URI reference identifying the problem type.
    pub problem_type: Option<String>,
    /// `status`: the response status.
    pub status: u16,
    /// `title`: a short summary of the problem type.
    pub title: String,
    /// `detail`: an explanation of this occurrence.
    pub detail: String,
    /// `instance`: a URI reference identifying this occurrence.
    pub instance: Option<String>,
    /// Extension members.
    pub extensions: Map<String, Value>,
}

pub(crate) const STANDARD_MEMBERS: [&str; 5] = ["type", "status", "title", "detail", "instance"];

pub(crate) fn is_standard_member(name: &str) -> bool {
    STANDARD_MEMBERS.contains(&name)
}

impl Serialize for ProblemDetails {
    fn serialize<S: Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        let mut map = serializer.serialize_map(None)?;
        if let Some(problem_type) = &self.problem_type {
            map.serialize_entry("type", problem_type)?;
        }
        map.serialize_entry("status", &self.status)?;
        map.serialize_entry("title", &self.title)?;
        map.serialize_entry("detail", &self.detail)?;
        if let Some(instance) = &self.instance {
            map.serialize_entry("instance", instance)?;
        }
        for (name, value) in &self.extensions {
            if !is_standard_member(name) {
                map.serialize_entry(name, value)?;
            }
        }
        map.end()
    }
}
