FROM eclipse-temurin:25-jre-alpine
RUN addgroup -g 1000 appgroup \
    && adduser -D -H -u 1000 -G appgroup -h /app -s /sbin/nologin appuser \
    && mkdir -p /app /data \
    && chown -R appuser:appgroup /app /data
WORKDIR /app
COPY --chown=appuser:appgroup target/app.jar app.jar
USER appuser
EXPOSE 7000
HEALTHCHECK --interval=30s --timeout=5s --start-period=25s --retries=3 \
    CMD wget --spider -q http://localhost:7000/api/health || exit 1
CMD ["java", "-jar", "app.jar"]
