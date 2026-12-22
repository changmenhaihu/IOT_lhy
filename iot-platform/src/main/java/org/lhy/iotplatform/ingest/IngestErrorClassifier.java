package org.lhy.iotplatform.ingest;

import org.lhy.iotplatform.deadletter.DeadLetterErrorType;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.sql.DataTruncation;
import java.sql.SQLDataException;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;

/**
 * 入库异常归类。
 * <p>
 * 由入库流水线与死信重放共用，保证"首次失败"与"重放失败"对同一条数据
 * 得出一致的 {@link DeadLetterErrorType}，避免两侧分类口径漂移。
 */
public final class IngestErrorClassifier {

    private IngestErrorClassifier() {
    }

    /** 连接类故障：可整批回队重试，不属于数据问题。 */
    public static boolean isConnectionFailure(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLException sqlException) {
                String sqlState = sqlException.getSQLState();
                if (sqlState != null && sqlState.startsWith("08")) {
                    return true;
                }
            }
            if (current instanceof SQLTransientConnectionException
                    || current instanceof SQLNonTransientConnectionException
                    || current instanceof SQLTimeoutException
                    || current instanceof SocketTimeoutException
                    || current instanceof ConnectException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /** 数据类异常归 DATA，其余归 UNKNOWN。 */
    public static DeadLetterErrorType classify(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof DataTruncation
                    || current instanceof SQLDataException
                    || current instanceof SQLIntegrityConstraintViolationException) {
                return DeadLetterErrorType.DATA;
            }
            if (current instanceof SQLException sqlException) {
                String sqlState = sqlException.getSQLState();
                if (sqlState != null && (sqlState.startsWith("22") || sqlState.startsWith("23"))) {
                    return DeadLetterErrorType.DATA;
                }
            }
            current = current.getCause();
        }
        return DeadLetterErrorType.UNKNOWN;
    }

    /** 取根因摘要，便于落库与日志定位。 */
    public static String rootMessage(Throwable throwable) {
        Throwable root = throwable;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }
}