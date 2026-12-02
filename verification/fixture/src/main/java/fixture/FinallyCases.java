package fixture;

public class FinallyCases {
    int masked() {
        try {
            return 1;
        } finally {
            return 2; // expect ReturnFromFinallyBlock
        }
    }

    int ordinary() {
        try {
            return 1;
        } finally {
            Math.abs(-1);
        }
    }
}
