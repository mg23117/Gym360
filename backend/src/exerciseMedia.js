"use strict";
// Se registra DESPUÉS del middleware /api que verifica el Firebase ID token.
const IMAGE_MAX = 5 * 1024 * 1024;
const VIDEO_MAX = 20 * 1024 * 1024;
const MIME = new Set(["image/jpeg", "image/png", "image/webp", "video/mp4"]);
function detectMedia(bytes, mime) {
  if (!Buffer.isBuffer(bytes) || !MIME.has(mime)) return null;
  if (mime === "video/mp4") return bytes.length >= 12 && bytes.length <= VIDEO_MAX && bytes.toString("ascii", 4, 8) === "ftyp" ? "video" : null;
  if (bytes.length > IMAGE_MAX) return null;
  if (mime === "image/jpeg" && bytes.length >= 3 && bytes[0] === 255 && bytes[1] === 216 && bytes[2] === 255) return "image";
  if (mime === "image/png" && bytes.subarray(0, 8).equals(Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]))) return "image";
  if (mime === "image/webp" && bytes.length >= 12 && bytes.toString("ascii", 0, 4) === "RIFF" && bytes.toString("ascii", 8, 12) === "WEBP") return "image";
  return null;
}
function registerExerciseMedia(app, { db, ApiError, multer, cloudinary }) {
  const reject = (status, code, message) => new ApiError(status, code, message);
  const upload = multer({ storage: multer.memoryStorage(), limits: { fileSize: VIDEO_MAX, files: 1, fields: 0, parts: 2 }, fileFilter(req, file, cb) { if (!MIME.has(file.mimetype)) return cb(reject(400, "INVALID_MEDIA", "Solo JPEG, PNG, WebP o MP4.")); cb(null, true); } }).single("media");
  let inFlight = 0;
  app.post("/api/exercises/media", async (req, res, next) => {
    try {
      if (!req.authUid || !(await db.doc(`admin_users/${req.authUid}`).get()).exists) throw reject(403, "ADMIN_REQUIRED", "Solo administradores pueden cargar archivos.");
      if (!process.env.CLOUDINARY_CLOUD_NAME || !process.env.CLOUDINARY_API_KEY || !process.env.CLOUDINARY_API_SECRET) throw reject(503, "MEDIA_STORAGE_DISABLED", "Configura Cloudinary en Render.");
      if (inFlight >= 2) throw reject(429, "UPLOAD_BUSY", "Hay otras cargas en curso. Intenta nuevamente.");
      inFlight++; let released = false; const release = () => { if (!released) { released = true; inFlight--; } }; res.once("finish", release); res.once("close", release);
      next();
    } catch (error) { next(error); }
  }, upload, async (req, res, next) => {
    try {
      const type = detectMedia(req.file?.buffer, req.file?.mimetype);
      if (!type) throw reject(400, "INVALID_MEDIA", "Archivo inválido o demasiado grande. Imágenes: 5 MB; vídeos: 20 MB.");
      cloudinary.config({ cloud_name: process.env.CLOUDINARY_CLOUD_NAME, api_key: process.env.CLOUDINARY_API_KEY, api_secret: process.env.CLOUDINARY_API_SECRET, secure: true });
      const result = await new Promise((resolve, rejectUpload) => {
        const stream = cloudinary.uploader.upload_stream({ folder: type === "video" ? "gym360/exercises/videos" : "gym360/exercises/images", resource_type: type, overwrite: false, allowed_formats: type === "video" ? ["mp4"] : ["jpg", "jpeg", "png", "webp"] }, (error, asset) => error ? rejectUpload(error) : resolve(asset));
        stream.on("error", rejectUpload); stream.end(req.file.buffer);
      });
      if (!result || typeof result.secure_url !== "string" || !result.secure_url.startsWith("https://res.cloudinary.com/")) throw reject(502, "MEDIA_UPLOAD_FAILED", "No se recibió una URL válida de Cloudinary.");
      res.status(201).json({ mediaUrl: result.secure_url, resourceType: type });
    } catch (error) { next(error); }
  });
}
module.exports = { registerExerciseMedia, detectMedia, IMAGE_MAX, VIDEO_MAX };
